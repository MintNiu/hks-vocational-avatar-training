package com.xihack.vocational.domain.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 内容分发后的平台权益结算记录。
 */
public record EcosystemSettlement(
        Long id,
        Long distributionId,
        BigDecimal grossAmount,
        BigDecimal creatorAmount,
        BigDecimal platformPoints,
        String status,
        LocalDateTime createdAt
) {
}
