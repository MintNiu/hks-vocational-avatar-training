package com.xihack.vocational.domain.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 家长查看的幼儿聊天报告。字段沿用通用评分报告，同时包含场景和会话上下文。
 */
public record ChildTrainingReport(
        Long childId,
        Long sessionId,
        String scenarioName,
        BigDecimal totalScore,
        List<String> feedback,
        String modelName,
        String rubricVersion,
        LocalDateTime createdAt
) {
}
