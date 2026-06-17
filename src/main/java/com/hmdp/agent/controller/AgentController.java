package com.hmdp.agent.controller;

import com.hmdp.agent.dto.ChatRequest;
import com.hmdp.agent.dto.ChatResponse;
import com.hmdp.agent.memory.ConversationMemory;
import com.hmdp.agent.service.AgentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agent 对话控制器
 *
 * 提供两种接入方式：
 * 1. REST API (POST /agent/chat): 同步对话，适合调试和简单集成
 * 2. WebSocket (/ws/agent/chat): 异步对话，支持流式推送，适合前端聊天界面
 *
 * 面试要点：为什么两种都要提供？
 * - REST: 适合移动端弱网环境、脚本调用、自动化测试
 * - WebSocket: 适合 Web 前端聊天界面，避免轮询，体验更好
 */
@Slf4j
@RestController
@RequestMapping("/agent")
public class AgentController {

    @Resource
    private AgentService agentService;

    @Resource
    private ConversationMemory conversationMemory;

    @Resource
    private SimpMessagingTemplate messagingTemplate;

    // ================================================================
    // REST API —— 同步对话
    // ================================================================

    /**
     * 发起对话（REST 同步模式）
     *
     * 请求示例：
     * POST /agent/chat
     * {
     *   "message": "推荐3家评分高的火锅店",
     *   "sessionId": "abc123"  // 首次可不传，系统自动生成
     * }
     *
     * 响应示例：
     * {
     *   "content": "为您找到3家火锅店：...",
     *   "sessionId": "abc123",
     *   "toolsCalled": ["searchRestaurants"],  // 调试用
     *   "success": true
     * }
     */
    @PostMapping("/chat")
    public ChatResponse chat(@RequestBody ChatRequest request) {
        log.info("[Agent REST] session={}, message={}",
                request.getSessionId(), truncate(request.getMessage(), 50));

        ChatResponse response = agentService.chat(request);

        // 同时写入 Redis 记忆（供后续多轮对话使用）
        if (response.getSuccess()) {
            conversationMemory.save(
                    response.getSessionId(),
                    request.getMessage(),
                    response.getContent()
            );
        }

        return response;
    }

    /**
     * 获取对话历史
     *
     * GET /agent/history/{sessionId}
     */
    @GetMapping("/history/{sessionId}")
    public List<ConversationMemory.Message> getHistory(@PathVariable String sessionId) {
        return conversationMemory.getHistory(sessionId);
    }

    /**
     * 清除对话历史（用户想重新开始对话时）
     *
     * DELETE /agent/session/{sessionId}
     */
    @DeleteMapping("/session/{sessionId}")
    public Map<String, Object> clearSession(@PathVariable String sessionId) {
        conversationMemory.clear(sessionId);
        return Map.of("success", true, "message", "会话已清除");
    }

    /**
     * 健康检查
     */
    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "agent", "黑马点评智能助手 v1.0",
                "timestamp", System.currentTimeMillis()
        );
    }

    // ================================================================
    // WebSocket —— 异步对话（STOMP 协议）
    // ================================================================

    /**
     * WebSocket 对话端点
     *
     * 前端连接示例（JavaScript）：
     * const stomp = Stomp.client('ws://localhost:8081/ws');
     * stomp.connect({}, () => {
     *     stomp.subscribe('/user/queue/agent/reply', (msg) => {
     *         document.body.append(JSON.parse(msg.body).content);
     *     });
     *     stomp.send('/app/agent/chat', {}, JSON.stringify({
     *         message: '推荐好吃的火锅店',
     *         sessionId: localStorage.getItem('sessionId')
     *     }));
     * });
     */
    @MessageMapping("/agent/chat")
    public void chatWebSocket(@Payload ChatRequest request,
                               SimpMessageHeaderAccessor headerAccessor) {
        String wsSessionId = headerAccessor.getSessionId();
        String chatSessionId = request.getSessionId() != null
                ? request.getSessionId()
                : UUID.randomUUID().toString().substring(0, 8);
        request.setSessionId(chatSessionId);

        log.info("[Agent WS] wsSession={}, chatSession={}, message={}",
                wsSessionId, chatSessionId, truncate(request.getMessage(), 50));

        try {
            // 先发送"思考中"状态
            messagingTemplate.convertAndSendToUser(
                    wsSessionId, "/queue/agent/reply",
                    Map.of("type", "thinking", "content", "正在分析您的需求...",
                           "sessionId", chatSessionId)
            );

            // 调用 Agent
            ChatResponse response = agentService.chat(request);

            // 发送最终回复
            messagingTemplate.convertAndSendToUser(
                    wsSessionId, "/queue/agent/reply",
                    Map.of("type", "reply",
                           "content", response.getContent(),
                           "sessionId", response.getSessionId(),
                           "toolsCalled", response.getToolsCalled() != null
                                   ? response.getToolsCalled() : List.of(),
                           "success", response.getSuccess())
            );

            // 持久化到 Redis
            if (response.getSuccess()) {
                conversationMemory.save(
                        response.getSessionId(),
                        request.getMessage(),
                        response.getContent()
                );
            }

        } catch (Exception e) {
            log.error("[Agent WS] error", e);
            messagingTemplate.convertAndSendToUser(
                    wsSessionId, "/queue/agent/reply",
                    Map.of("type", "error",
                           "content", "抱歉，系统出错了：" + e.getMessage(),
                           "sessionId", chatSessionId)
            );
        }
    }

    private String truncate(String s, int max) {
        return s != null && s.length() > max ? s.substring(0, max) + "..." : s;
    }
}
