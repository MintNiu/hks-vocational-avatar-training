package com.xihack.vocational.interfaces.rest.ecosystem;

import com.xihack.vocational.application.command.CreateContentAssetCommand;
import com.xihack.vocational.application.command.CreateDistributionCommand;
import com.xihack.vocational.application.command.CreateSettlementCommand;
import com.xihack.vocational.application.service.EcosystemApplicationService;
import com.xihack.vocational.common.ApiResponse;
import com.xihack.vocational.domain.model.EcosystemContentAsset;
import com.xihack.vocational.domain.model.EcosystemOverview;
import com.xihack.vocational.domain.model.EcosystemSettlement;
import com.xihack.vocational.domain.model.McnDistributionLink;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * P6 生态能力 REST 适配器。
 */
@RestController
@RequestMapping("/api/v1/ecosystem")
public class EcosystemController {

    private final EcosystemApplicationService applicationService;

    public EcosystemController(EcosystemApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @GetMapping("/overview")
    public ApiResponse<EcosystemRestDto.OverviewResponse> overview() {
        return ApiResponse.ok(toOverviewResponse(applicationService.overview()));
    }

    @PostMapping("/assets")
    public ApiResponse<EcosystemRestDto.AssetResponse> createAsset(
            @Valid @RequestBody EcosystemRestDto.CreateAssetRequest request
    ) {
        EcosystemContentAsset asset = applicationService.createAsset(new CreateContentAssetCommand(
                request.scenarioId(),
                request.name(),
                request.locale(),
                request.channel(),
                request.deliveryMode()
        ));
        return ApiResponse.ok(toAssetResponse(asset));
    }

    @GetMapping("/assets/{assetId}")
    public ApiResponse<EcosystemRestDto.AssetResponse> asset(@PathVariable Long assetId) {
        return ApiResponse.ok(toAssetResponse(applicationService.asset(assetId)));
    }

    @PatchMapping("/assets/{assetId}/copyright")
    public ApiResponse<EcosystemRestDto.AssetResponse> registerCopyright(@PathVariable Long assetId) {
        return ApiResponse.ok(toAssetResponse(applicationService.registerCopyright(assetId)));
    }

    @PostMapping("/assets/{assetId}/distribution-links")
    public ApiResponse<EcosystemRestDto.DistributionResponse> createDistribution(
            @PathVariable Long assetId,
            @Valid @RequestBody EcosystemRestDto.CreateDistributionRequest request
    ) {
        McnDistributionLink link = applicationService.createDistribution(new CreateDistributionCommand(
                assetId,
                request.creatorName(),
                request.channel(),
                request.commissionRate()
        ));
        return ApiResponse.ok(toDistributionResponse(link));
    }

    @PostMapping("/distribution-links/{distributionId}/settlements")
    public ApiResponse<EcosystemRestDto.SettlementResponse> settle(
            @PathVariable Long distributionId,
            @Valid @RequestBody EcosystemRestDto.CreateSettlementRequest request
    ) {
        EcosystemSettlement settlement = applicationService.settle(new CreateSettlementCommand(
                distributionId,
                request.grossAmount()
        ));
        return ApiResponse.ok(toSettlementResponse(settlement));
    }

    private EcosystemRestDto.OverviewResponse toOverviewResponse(EcosystemOverview overview) {
        return new EcosystemRestDto.OverviewResponse(
                overview.contentAssetCount(),
                overview.registeredCopyrightCount(),
                overview.distributionLinkCount(),
                overview.settledCreatorAmount(),
                overview.recentAssets().stream().map(this::toAssetResponse).toList()
        );
    }

    private EcosystemRestDto.AssetResponse toAssetResponse(EcosystemContentAsset asset) {
        return new EcosystemRestDto.AssetResponse(
                asset.id(),
                asset.scenarioId(),
                asset.name(),
                asset.locale(),
                asset.channel(),
                asset.deliveryMode(),
                asset.scriptText(),
                asset.contentHash(),
                asset.copyrightStatus(),
                asset.copyrightTxId(),
                asset.createdAt()
        );
    }

    private EcosystemRestDto.DistributionResponse toDistributionResponse(McnDistributionLink link) {
        return new EcosystemRestDto.DistributionResponse(
                link.id(),
                link.assetId(),
                link.creatorName(),
                link.channel(),
                link.distributionCode(),
                link.commissionRate(),
                link.clicks(),
                link.orders(),
                link.createdAt()
        );
    }

    private EcosystemRestDto.SettlementResponse toSettlementResponse(EcosystemSettlement settlement) {
        return new EcosystemRestDto.SettlementResponse(
                settlement.id(),
                settlement.distributionId(),
                settlement.grossAmount(),
                settlement.creatorAmount(),
                settlement.platformPoints(),
                settlement.status(),
                settlement.createdAt()
        );
    }
}
