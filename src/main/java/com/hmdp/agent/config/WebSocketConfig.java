package com.hmdp.agent.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * WebSocket + STOMP 配置
 *
 * 面试要点：为什么用 STOMP 而不是裸 WebSocket？
 * 1. STOMP 提供发布/订阅模型，不需要手动管理连接-消息路由
 * 2. Spring 原生支持，与 @Controller 注解无缝集成
 * 3. 支持用户级消息推送（/user/queue/...）
 *
 * 连接流程：
 * 前端 → ws://localhost:8081/ws → STOMP CONNECT → 订阅 /user/queue/agent/reply
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // 启用简单消息代理（生产环境可替换为 RabbitMQ STOMP）
        // /topic: 广播消息
        // /queue: 点对点消息（配合 /user 前缀实现用户级推送）
        registry.enableSimpleBroker("/topic", "/queue");

        // 客户端发送消息到服务器的前缀
        // 例如 stomp.send('/app/agent/chat', ...)
        registry.setApplicationDestinationPrefixes("/app");

        // 用户级别的消息前缀
        // 配合 convertAndSendToUser() 实现 "发给特定用户"
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // WebSocket 连接端点
        // 前端通过 ws://localhost:8081/ws 连接
        registry.addEndpoint("/ws")
                .setAllowedOrigins("*")            // 开发阶段允许跨域
                .withSockJS();                    // 降级方案：不支持 WebSocket 时用 HTTP 长轮询
    }
}
