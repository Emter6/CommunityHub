package com.hmdp.agent.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Agent 回复结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatResponse {
    /** 大模型生成的自然语言回复 */
    private String content;

    /** 会话ID */
    private String sessionId;

    /** 本次对话中调用了哪些工具（用于 debug 和面试展示） */
    private java.util.List<String> toolsCalled;

    /** 是否成功 */
    private Boolean success;

    public static ChatResponse ok(String content, String sessionId, java.util.List<String> toolsCalled) {
        return ChatResponse.builder()
                .content(content)
                .sessionId(sessionId)
                .toolsCalled(toolsCalled)
                .success(true)
                .build();
    }

    public static ChatResponse fail(String errorMsg, String sessionId) {
        return ChatResponse.builder()
                .content(errorMsg)
                .sessionId(sessionId)
                .success(false)
                .build();
    }
}
