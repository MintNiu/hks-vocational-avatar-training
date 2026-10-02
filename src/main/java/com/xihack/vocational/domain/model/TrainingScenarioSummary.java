package com.xihack.vocational.domain.model;

import java.time.LocalDateTime;

/**
 * 教师端场景目录项，包含场景启停状态和创建时间。
 */
public record TrainingScenarioSummary(
        Long id,
        String name,
        String jobRole,
        String objective,
        String avatarName,
        boolean enabled,
        LocalDateTime createdAt
) {
}
