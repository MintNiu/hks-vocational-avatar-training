package com.xihack.vocational.domain.repository;

import com.xihack.vocational.domain.model.EcosystemContentAsset;
import com.xihack.vocational.domain.model.EcosystemOverview;

import java.util.Optional;

/**
 * 内容资产仓储端口。
 */
public interface EcosystemContentAssetRepository {

    EcosystemContentAsset save(EcosystemContentAsset asset);

    Optional<EcosystemContentAsset> findById(Long assetId);

    EcosystemContentAsset updateCopyright(EcosystemContentAsset asset);

    EcosystemOverview overview();
}
