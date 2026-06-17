package com.hmdp.agent.dto;

import lombok.Data;

/**
 * 用户发起的对话请求
 */
@Data
public class ChatRequest {
    /** 用户输入的自然语言文本 */
    private String message;

    /** 会话ID，用于关联多轮对话。首次对话可不传，系统自动生成 */
    private String sessionId;

    /** 用户ID，用于个性化推荐（可选） */
    private Long userId;
}
