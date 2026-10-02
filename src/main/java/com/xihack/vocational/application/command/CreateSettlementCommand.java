package com.xihack.vocational.application.command;

import java.math.BigDecimal;

/**
 * 创建平台权益结算命令。
 */
public record CreateSettlementCommand(
        Long distributionId,
        BigDecimal grossAmount
) {
}
