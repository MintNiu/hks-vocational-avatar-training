package com.xihack.vocational.domain.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 家长查看的幼儿聊天报告。幼儿课堂只记录聊天与异常反馈，totalScore 固定为空。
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
