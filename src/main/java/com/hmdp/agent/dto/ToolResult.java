package com.hmdp.agent.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工具调用结果，用于记录 Agent 调用了哪些工具及其输出
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolResult {
    private String toolName;
    private String parameters;
    private String resultSummary;
    private long costMs;
}
