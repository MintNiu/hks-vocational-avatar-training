package com.xihack.vocational.domain.model;

/**
 * 教师维护场景时提交的基本信息。
 */
public record TrainingScenarioDraft(
        String name,
        String jobRole,
        String objective,
        String avatarName
) {
}
