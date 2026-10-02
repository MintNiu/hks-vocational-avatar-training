package com.xihack.vocational.interfaces.rest.progress;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 学习档案接口 DTO。
 */
public final class TrainingProgressRestDto {

    private TrainingProgressRestDto() {
    }

    public record SessionSummaryResponse(
            Long sessionId,
            String scenarioName,
            String jobRole,
            String status,
            LocalDateTime startedAt,
            LocalDateTime completedAt,
            BigDecimal totalScore,
            LocalDateTime reportCreatedAt
    ) {
    }

    public record HistoryResponse(List<SessionSummaryResponse> items) {
    }
}
