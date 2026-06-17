package com.hmdp.agent.config;

import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiChatModelName;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Agent 核心配置
 * - 初始化大模型连接（DeepSeek API，兼容 OpenAI 协议）
 * - 注册工具类（Function Calling）
 * - 配置对话记忆（消息窗口模式，保留最近N轮）
 */
@Slf4j
@Configuration
public class AgentConfig {

    @Value("${agent.deepseek.api-key:sk-your-api-key-here}")
    private String apiKey;

    @Value("${agent.deepseek.base-url:https://api.deepseek.com}")
    private String baseUrl;

    @Value("${agent.deepseek.model:deepseek-chat}")
    private String modelName;

    @Value("${agent.memory.max-messages:20}")
    private int maxMessages;

    /**
     * 初始化 DeepSeek ChatModel（兼容 OpenAI 协议）
     * 使用较低温度保证工具调用准确性
     */
    @Bean
    public OpenAiChatModel chatModel() {
        log.info("Initializing Agent ChatModel: baseUrl={}, model={}", baseUrl, modelName);
        OpenAiChatModel.OpenAiChatModelBuilder builder = OpenAiChatModel.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(0.3)       // 低温度保证工具调用准确性
                .timeout(Duration.ofSeconds(30))  // 请求超时时间：30秒
                .maxRetries(2)  // 最大重试次数：2次
                .logRequests(true)      // 开发阶段打印请求日志
                .logResponses(true);
        return builder.build();
    }

    /**
     * 对话记忆：滑动窗口模式，保留最近 maxMessages 条消息
     * 超过窗口的消息自动丢弃，避免 token 超出限制
     *
     * 面试要点：
     * - TokenWindowChatMemory：按 token 数截断（更精确控制成本）
     * - MessageWindowChatMemory：按消息条数截断（更简单）
     * - 生产环境建议：用 Redis 持久化 ChatMemory，支持分布式部署
     */
    @Bean
    public ChatMemory chatMemory() {
        return MessageWindowChatMemory.withMaxMessages(maxMessages);
    }

    // ============================================================
    // 以下是简化版 Agent 使用说明（面试必问）
    // ============================================================
    //
    // 为什么不用 Agent (AiServices) 模式，而是手动编排？
    //
    // 1. AiServices 通过 Java 接口 + @Tool 注解自动管理 function calling，
    //    适合生产环境快速迭代。
    // 2. 但学习阶段建议手动编排（见 AgentService），因为：
    //    a) 更深入理解 LLM → Function Call → 执行 → 回传 的完整流程
    //    b) 面试时能讲清楚底层原理
    //    c) 更容易加入日志、降级、监控等工程化能力
    //
    // 生产环境可升级为：
    //   @Bean
    //   public Agent agent(ChatLanguageModel model, ShopTools shop, ...) {
    //       return AiServices.builder(Agent.class)
    //           .chatLanguageModel(model)
    //           .tools(shop, blog, voucher, order)
    //           .chatMemory(chatMemory())
    //           .build();
    //   }
}
