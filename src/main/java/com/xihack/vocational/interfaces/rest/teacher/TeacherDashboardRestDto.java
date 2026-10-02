package com.xihack.vocational.interfaces.rest.teacher;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 教师端工作台接口 DTO。
 */
public final class TeacherDashboardRestDto {

    private TeacherDashboardRestDto() {
    }

    public record DashboardResponse(
            long totalSessions,
            long completedSessions,
            BigDecimal averageScore,
            long activeScenarios,
            List<RecentSessionResponse> recentSessions
    ) {
    }

    public record RecentSessionResponse(
            Long sessionId,
            String learnerName,
            String scenarioName,
            String status,
            LocalDateTime startedAt,
            BigDecimal totalScore
    ) {
    }

    public record ScenarioResponse(
            Long id,
            String name,
            String jobRole,
            String objective,
            String avatarName,
            boolean enabled,
            LocalDateTime createdAt
    ) {
    }

    public record ScenarioRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 80) String jobRole,
            @NotBlank @Size(max = 1000) String objective,
            @NotBlank @Size(max = 80) String avatarName
    ) {
    }

    public record EnabledRequest(@NotNull Boolean enabled) {
    }
}
