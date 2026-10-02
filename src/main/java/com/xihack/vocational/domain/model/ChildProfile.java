package com.xihack.vocational.domain.model;

import java.time.LocalDateTime;

/**
 * 幼儿档案。guardianId 是家长查看报告时使用的关联标识，不代表登录授权。
 */
public record ChildProfile(
        Long id,
        Long classId,
        String name,
        Long guardianId,
        String guardianName,
        LocalDateTime createdAt
) {
}
