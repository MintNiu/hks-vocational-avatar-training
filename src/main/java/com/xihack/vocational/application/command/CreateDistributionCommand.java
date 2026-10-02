package com.xihack.vocational.application.command;

import java.math.BigDecimal;

/**
 * 创建 MCN 分发链接命令。
 */
public record CreateDistributionCommand(
        Long assetId,
        String creatorName,
        String channel,
        BigDecimal commissionRate
) {
}
