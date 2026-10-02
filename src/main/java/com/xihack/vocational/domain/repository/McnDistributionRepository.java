package com.xihack.vocational.domain.repository;

import com.xihack.vocational.domain.model.McnDistributionLink;

import java.util.Optional;

/**
 * MCN 分发仓储端口。
 */
public interface McnDistributionRepository {

    McnDistributionLink save(McnDistributionLink link);

    Optional<McnDistributionLink> findById(Long distributionId);
}
