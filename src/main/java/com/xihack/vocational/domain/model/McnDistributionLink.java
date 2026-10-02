package com.xihack.vocational.domain.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * MCN 达人矩阵分发链接。
 */
public record McnDistributionLink(
        Long id,
        Long assetId,
        String creatorName,
        String channel,
        String distributionCode,
        BigDecimal commissionRate,
        int clicks,
        int orders,
        LocalDateTime createdAt
) {
}
