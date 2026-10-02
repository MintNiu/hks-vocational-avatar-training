package com.xihack.vocational.domain.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 学员学习档案中的实训摘要。
 */
public record TrainingSessionSummary(
        Long sessionId,
        String scenarioName,
        String jobRole,
        SessionStatus status,
        LocalDateTime startedAt,
        LocalDateTime completedAt,
        BigDecimal totalScore,
        LocalDateTime reportCreatedAt
) {
}
