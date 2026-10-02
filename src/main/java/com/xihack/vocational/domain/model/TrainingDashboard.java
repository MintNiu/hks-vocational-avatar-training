package com.xihack.vocational.domain.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 教师工作台的聚合查询结果。
 */
public record TrainingDashboard(
        long totalSessions,
        long completedSessions,
        BigDecimal averageScore,
        long activeScenarios,
        List<RecentSession> recentSessions
) {

    /**
     * 工作台最近实训记录。
     */
    public record RecentSession(
            Long sessionId,
            String learnerName,
            String scenarioName,
            String status,
            LocalDateTime startedAt,
            BigDecimal totalScore
    ) {
    }
}
