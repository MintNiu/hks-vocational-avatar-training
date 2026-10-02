package com.xihack.vocational.domain.model;

import java.time.LocalDateTime;

/**
 * 教师工作台中的班级聚合。首版只承载业务关系，不包含登录权限信息。
 */
public record TrainingClass(
        Long id,
        String name,
        String teacherName,
        String description,
        LocalDateTime createdAt
) {
}
