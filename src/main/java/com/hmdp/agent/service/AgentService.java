package com.hmdp.agent.service;

import cn.hutool.json.JSONUtil;
import com.hmdp.agent.dto.ChatRequest;
import com.hmdp.agent.dto.ChatResponse;
import com.hmdp.agent.dto.ToolResult;
import com.hmdp.agent.tool.BlogTools;
import com.hmdp.agent.tool.OrderTools;
import com.hmdp.agent.tool.ShopTools;
import com.hmdp.agent.tool.VoucherTools;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.output.Response;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Agent 核心服务 —— 手动编排 Function Calling 流程
 *
 * ======== 面试必考点：Agent 的完整调用流程 ========
 *
 * 1. 用户输入自然语言
 * 2. 构建 System Prompt（角色定义 + 工具列表）
 * 3. LLM 分析意图，决定是否需要调用工具
 *     - 不需要工具 → 直接生成回复
 *     - 需要工具 → 输出 <function_call>toolName(params)</function_call>
 * 4. 解析 function_call，反射调用对应的 @Tool 方法
 * 5. 将工具结果追加到对话上下文
 * 6. LLM 基于工具结果生成最终的自然语言回复
 * 7. 将本轮对话存入 ChatMemory，待下一轮使用
 *
 * 为什么不用 LangChain4j 的 AiServices 自动模式？
 * - AiServices 封装得太好，面试时讲不出底层原理
 * - 手动编排让你清楚每一步在做什么
 * - 方便加入日志、降级、监控等工程化能力
 *
 * @see dev.langchain4j.service.AiServices 生产环境可用此简化
 */
@Slf4j
@Service
public class AgentService {

    @Resource
    private OpenAiChatModel chatModel;

    @Resource
    private ChatMemory chatMemory;

    @Resource
    private ShopTools shopTools;
    @Resource
    private BlogTools blogTools;
    @Resource
    private VoucherTools voucherTools;
    @Resource
    private OrderTools orderTools;

    /** 工具调用正则：<function_call>toolName(json_params)</function_call> */
    private static final Pattern FUNCTION_CALL_PATTERN =
            Pattern.compile("<function_call>(.*?)\\((.*?)\\)</function_call>", Pattern.DOTALL);

    /** 所有可用工具的元数据映射 */
    private final Map<String, ToolMeta> toolRegistry = new LinkedHashMap<>();

    /**
     * 工具元数据
     */
    private static class ToolMeta {
        String name;
        String description;
        Object instance;
        Method method;
        List<ParamMeta> params = new ArrayList<>();
    }

    private static class ParamMeta {
        String name;
        String description;
        Class<?> type;
    }

    public AgentService() {
        // 初始化时扫描所有 @Tool 方法，构建工具注册表
        registerTools(shopTools);
        registerTools(blogTools);
        registerTools(voucherTools);
        registerTools(orderTools);
        log.info("Agent Tool Registry initialized with {} tools: {}",
                toolRegistry.size(), toolRegistry.keySet());
    }

    /**
     * 核心对话入口
     *
     * @param request 用户输入 + sessionId
     * @return Agent 回复（自然语言）
     */
    public ChatResponse chat(ChatRequest request) {
        long startTime = System.currentTimeMillis();
        String sessionId = request.getSessionId() != null
                ? request.getSessionId()
                : UUID.randomUUID().toString().substring(0, 8);

        List<String> toolsCalled = new ArrayList<>();

        try {
            // ====== Step 1: 加载对话历史 ======
            List<ChatMessage> history = chatMemory.messages();
            log.debug("Session {} has {} history messages", sessionId, history.size());

            // 如果历史为空，注入 system prompt
            if (history.isEmpty()) {
                history.add(SystemMessage.from(buildSystemPrompt()));
            }

            // ====== Step 2: 添加用户消息 ======
            history.add(UserMessage.from(request.getMessage()));

            // ====== Step 3: 第一次 LLM 调用 —— 意图识别 ======
            Response<AiMessage> response = chatModel.generate(history);
            String llmOutput = response.content().text();
            log.info("[Agent] Session={} | LLM raw output: {}", sessionId, truncate(llmOutput, 200));

            // ====== Step 4: 判断是否需要工具调用 ======
            Matcher matcher = FUNCTION_CALL_PATTERN.matcher(llmOutput);

            String finalReply;
            if (matcher.find()) {
                // ----- 需要工具调用 -----
                String toolName = matcher.group(1).trim();
                String paramsJson = matcher.group(2).trim();

                log.info("[Agent] Tool call detected: {} | params: {}", toolName, paramsJson);
                toolsCalled.add(toolName + "(" + paramsJson + ")");

                // 调用工具
                long toolStart = System.currentTimeMillis();
                String toolResult = executeTool(toolName, paramsJson);
                long toolCost = System.currentTimeMillis() - toolStart;
                log.info("[Agent] Tool {} executed in {}ms, result: {}",
                        toolName, toolCost, truncate(toolResult, 100));

                // 将工具结果注入上下文
                history.add(AiMessage.from(llmOutput));  // LLM 的工具调用意图
                history.add(UserMessage.from(
                        "工具执行结果如下，请基于这些结果回答用户：\n\n" + toolResult));

                // ====== Step 5: 第二次 LLM 调用 —— 基于工具结果生成最终回复 ======
                Response<AiMessage> finalResponse = chatModel.generate(history);
                finalReply = finalResponse.content().text();
            } else {
                // ----- 无需工具，直接回复 -----
                finalReply = llmOutput;
            }

            // ====== Step 6: 保存对话历史 ======
            chatMemory.add(UserMessage.from(request.getMessage()));
            chatMemory.add(AiMessage.from(finalReply));

            long totalCost = System.currentTimeMillis() - startTime;
            log.info("[Agent] Session={} completed in {}ms, tools called: {}",
                    sessionId, totalCost, toolsCalled);

            return ChatResponse.ok(finalReply, sessionId, toolsCalled);

        } catch (Exception e) {
            log.error("[Agent] Session={} error", sessionId, e);
            return ChatResponse.fail(
                    "抱歉，我暂时遇到了问题：" + e.getMessage() + "\n请稍后重试或换个方式提问~",
                    sessionId);
        }
    }

    // ========================================================================
    // System Prompt 构建 —— Agent 的人设和工具使用规则
    // ========================================================================

    private String buildSystemPrompt() {
        StringBuilder sb = new StringBuilder();
        sb.append("你是【黑马点评】的AI智能助手，名字叫【小黑】。\n");
        sb.append("你的任务是帮助用户发现好餐厅、了解优惠信息、查看用户评价。\n\n");

        sb.append("## 行为准则\n");
        sb.append("1. 回答要简洁自然，像朋友聊天一样，每次回复控制在200字以内\n");
        sb.append("2. 如果用户提供了足够的信息（类型、价格、位置等），优先调用工具查数据\n");
        sb.append("3. 如果用户只说【推荐】【好吃】等模糊需求，先调用 listShopTypes 展示可选类型\n");
        sb.append("4. 搜索结果按评分从高到低展示，主动提醒用户可以进一步筛选\n");
        sb.append("5. 涉及下单操作，一定要先确认用户意图，不要自动下单\n\n");

        sb.append("## 工具调用格式\n");
        sb.append("当你需要查询数据时，必须使用以下格式：\n");
        sb.append("<function_call>工具名(参数JSON)</function_call>\n\n");
        sb.append("示例：\n");
        sb.append("- <function_call>searchRestaurants({\"type\":\"火锅\",\"minScore\":4})</function_call>\n");
        sb.append("- <function_call>getShopDetail({\"shopId\":1})</function_call>\n");
        sb.append("- <function_call>queryVouchersByShop({\"shopId\":5})</function_call>\n\n");

        sb.append("## 可用工具列表\n");
        for (ToolMeta meta : toolRegistry.values()) {
            sb.append(String.format("- **%s**: %s\n", meta.name, meta.description));
            if (!meta.params.isEmpty()) {
                sb.append("  参数：");
                for (ParamMeta p : meta.params) {
                    sb.append(String.format("%s(%s, %s) ",
                            p.name, p.type.getSimpleName(), p.description));
                }
                sb.append("\n");
            }
        }
        sb.append("\n现在，请开始为用户服务。");
        return sb.toString();
    }

    // ========================================================================
    // 工具注册 —— 扫描 @Tool 注解，构建可调用的方法映射
    // ========================================================================

    private void registerTools(Object toolInstance) {
        for (Method method : toolInstance.getClass().getDeclaredMethods()) {
            dev.langchain4j.agent.tool.Tool toolAnno =
                    method.getAnnotation(dev.langchain4j.agent.tool.Tool.class);
            if (toolAnno == null) continue;

            ToolMeta meta = new ToolMeta();
            meta.name = method.getName();
            meta.description = String.join(" ", toolAnno.value());
            meta.instance = toolInstance;
            meta.method = method;

            // 扫描参数注解
            for (Parameter param : method.getParameters()) {
                dev.langchain4j.agent.tool.P pAnno =
                        param.getAnnotation(dev.langchain4j.agent.tool.P.class);
                if (pAnno != null) {
                    ParamMeta pm = new ParamMeta();
                    pm.name = param.getName();
                    pm.description = pAnno.value();
                    pm.type = param.getType();
                    meta.params.add(pm);
                }
            }
            toolRegistry.put(meta.name, meta);
        }
    }

    // ========================================================================
    // 工具执行 —— 反射调用 @Tool 方法
    // ========================================================================

    private String executeTool(String toolName, String paramsJson) {
        ToolMeta meta = toolRegistry.get(toolName);
        if (meta == null) {
            return "错误：未找到工具 " + toolName + "，可用工具：" + toolRegistry.keySet();
        }

        try {
            // 解析 JSON 参数 → 方法参数
            Object[] args = parseArgs(paramsJson, meta);
            // 反射调用
            Object result = meta.method.invoke(meta.instance, args);
            return result != null ? result.toString() : "工具执行完成（无返回数据）";
        } catch (Exception e) {
            log.error("[Agent] Tool {} execution failed", toolName, e);
            return "工具调用失败：" + e.getMessage();
        }
    }

    /**
     * 将 JSON 参数解析为方法参数数组
     * 策略：先尝试 JSON 完整解析，失败则按位置匹配
     */
    private Object[] parseArgs(String paramsJson, ToolMeta meta) {
        Object[] args = new Object[meta.params.size()];
        if (meta.params.isEmpty()) return args;

        // 尝试 JSON 解析
        try {
            Map<String, Object> paramMap = JSONUtil.parseObj(paramsJson);
            for (int i = 0; i < meta.params.size(); i++) {
                ParamMeta pm = meta.params.get(i);
                Object value = paramMap.get(pm.name);
                if (value != null) {
                    args[i] = convertValue(value, pm.type);
                }
            }
        } catch (Exception e) {
            // JSON 解析失败，尝试按顺序匹配
            log.warn("JSON parse failed for tool {}, trying positional match. Raw: {}",
                    meta.name, paramsJson);
            String[] parts = paramsJson.replaceAll("[\"'{}\\[\\]]", "").split(",");
            for (int i = 0; i < Math.min(parts.length, meta.params.size()); i++) {
                args[i] = convertValue(parts[i].trim(), meta.params.get(i).type);
            }
        }
        return args;
    }

    /**
     * 类型转换：String → 目标类型
     */
    private Object convertValue(Object value, Class<?> targetType) {
        if (value == null) return null;
        String str = value.toString().trim();
        if (str.isEmpty() || "null".equals(str)) return null;

        if (targetType == String.class) return str;
        if (targetType == Integer.class || targetType == int.class) {
            try { return Integer.parseInt(str); } catch (NumberFormatException e) { return null; }
        }
        if (targetType == Long.class || targetType == long.class) {
            try { return Long.parseLong(str); } catch (NumberFormatException e) { return null; }
        }
        if (targetType == Double.class || targetType == double.class) {
            try { return Double.parseDouble(str); } catch (NumberFormatException e) { return null; }
        }
        return str;
    }

    // ===== 辅助 =====

    private String truncate(String s, int max) {
        return s != null && s.length() > max ? s.substring(0, max) + "..." : s;
    }
}
