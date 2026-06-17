package com.hmdp.agent.memory;

import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 基于 Redis 的对话记忆管理器
 *
 * 面试要点（记忆管理的三种策略）：
 * 1. 全量保留：适合短对话，但 token 成本线性增长
 * 2. 滑动窗口：保留最近N轮，旧消息直接丢弃（本项目采用）
 * 3. 摘要压缩：用 LLM 定期将早期对话压缩为摘要，兼顾上下文和成本
 *
 * Redis Key 设计：
 *   agent:session:{sessionId} → List<Message>
 *   TTL: 30分钟自动过期，防止僵尸会话堆积
 */
@Slf4j
@Component
public class ConversationMemory {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /** Redis key 前缀 */
    private static final String KEY_PREFIX = "agent:session:";

    /** 会话过期时间（分钟） */
    private static final long TTL_MINUTES = 30;

    /** 最多保留的对话轮次（一轮 = user message + assistant reply） */
    private static final int MAX_ROUNDS = 10;

    /**
     * 对话消息
     */
    public static class Message {
        private String role;      // "user" 或 "assistant"
        private String content;
        private long timestamp;

        public Message() {}
        public Message(String role, String content) {
            this.role = role;
            this.content = content;
            this.timestamp = System.currentTimeMillis();
        }
        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
        public long getTimestamp() { return timestamp; }
        public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
    }

    /**
     * 保存一轮对话
     *
     * @param sessionId 会话ID
     * @param userMessage 用户消息
     * @param assistantReply AI回复
     */
    public void save(String sessionId, String userMessage, String assistantReply) {
        String key = KEY_PREFIX + sessionId;

        // 追加用户消息
        addMessage(key, new Message("user", userMessage));

        // 追加 AI 回复
        addMessage(key, new Message("assistant", assistantReply));

        // 刷新 TTL
        stringRedisTemplate.expire(key, Duration.ofMinutes(TTL_MINUTES));

        // 如果超过最大轮次，裁剪旧消息
        trimIfNeeded(key);

        log.debug("Session {} memory saved, rounds: {}", sessionId, getRoundCount(key));
    }

    /**
     * 获取对话历史（最近N轮）
     *
     * @param sessionId 会话ID
     * @return 对话消息列表
     */
    public List<Message> getHistory(String sessionId) {
        String key = KEY_PREFIX + sessionId;
        List<String> jsonList = stringRedisTemplate.opsForList().range(key, 0, -1);

        if (jsonList == null || jsonList.isEmpty()) {
            return new ArrayList<>();
        }

        List<Message> messages = new ArrayList<>();
        for (String json : jsonList) {
            try {
                Message msg = JSONUtil.toBean(json, Message.class);
                messages.add(msg);
            } catch (Exception e) {
                log.warn("Failed to parse message json: {}", json);
            }
        }
        return messages;
    }

    /**
     * 获取最近N条消息
     */
    public List<Message> getRecentMessages(String sessionId, int count) {
        String key = KEY_PREFIX + sessionId;
        Long size = stringRedisTemplate.opsForList().size(key);
        if (size == null || size == 0) return new ArrayList<>();

        long start = Math.max(0, size - count);
        List<String> jsonList = stringRedisTemplate.opsForList().range(key, start, -1);

        List<Message> messages = new ArrayList<>();
        if (jsonList != null) {
            for (String json : jsonList) {
                try {
                    messages.add(JSONUtil.toBean(json, Message.class));
                } catch (Exception ignore) {}
            }
        }
        return messages;
    }

    /**
     * 删除会话（用户主动清除或登出时调用）
     */
    public void clear(String sessionId) {
        stringRedisTemplate.delete(KEY_PREFIX + sessionId);
        log.info("Session {} memory cleared", sessionId);
    }

    /**
     * 检查会话是否存在
     */
    public boolean exists(String sessionId) {
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(KEY_PREFIX + sessionId));
    }

    // ===== 私有辅助方法 =====

    private void addMessage(String key, Message message) {
        stringRedisTemplate.opsForList().rightPush(key, JSONUtil.toJsonStr(message));
    }

    private void trimIfNeeded(String key) {
        Long size = stringRedisTemplate.opsForList().size(key);
        if (size != null && size > MAX_ROUNDS * 2) {  // 2条消息/轮
            // 从左侧裁剪多余的（最早的消息）
            long toRemove = size - MAX_ROUNDS * 2;
            for (int i = 0; i < toRemove; i++) {
                stringRedisTemplate.opsForList().leftPop(key);
            }
            log.debug("Session {} trimmed {} old messages", key, toRemove);
        }
    }

    private int getRoundCount(String key) {
        Long size = stringRedisTemplate.opsForList().size(key);
        return size == null ? 0 : (int) (size / 2);
    }
}
