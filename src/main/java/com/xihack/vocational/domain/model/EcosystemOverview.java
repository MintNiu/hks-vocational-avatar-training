package com.xihack.vocational.domain.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * P6 六项通用标准的演示概览。
 */
public record EcosystemOverview(
        long contentAssetCount,
        long registeredCopyrightCount,
        long distributionLinkCount,
        BigDecimal settledCreatorAmount,
        List<EcosystemContentAsset> recentAssets
) {
}
