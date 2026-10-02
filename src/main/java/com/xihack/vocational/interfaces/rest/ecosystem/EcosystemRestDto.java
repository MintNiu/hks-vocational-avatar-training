package com.xihack.vocational.interfaces.rest.ecosystem;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * P6 生态工作台接口 DTO。
 */
public final class EcosystemRestDto {

    private EcosystemRestDto() {
    }

    public record CreateAssetRequest(
            @NotNull @Positive Long scenarioId,
            @Size(max = 160) String name,
            @Size(max = 20) String locale,
            @Size(max = 40) String channel,
            @Size(max = 40) String deliveryMode
    ) {
    }

    public record CreateDistributionRequest(
            @NotBlank @Size(max = 80) String creatorName,
            @Size(max = 40) String channel,
            @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal commissionRate
    ) {
    }

    public record CreateSettlementRequest(
            @NotNull @DecimalMin("0.01") BigDecimal grossAmount
    ) {
    }

    public record AssetResponse(
            Long id,
            Long scenarioId,
            String name,
            String locale,
            String channel,
            String deliveryMode,
            String scriptText,
            String contentHash,
            String copyrightStatus,
            String copyrightTxId,
            LocalDateTime createdAt
    ) {
    }

    public record DistributionResponse(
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

    public record SettlementResponse(
            Long id,
            Long distributionId,
            BigDecimal grossAmount,
            BigDecimal creatorAmount,
            BigDecimal platformPoints,
            String status,
            LocalDateTime createdAt
    ) {
    }

    public record OverviewResponse(
            long contentAssetCount,
            long registeredCopyrightCount,
            long distributionLinkCount,
            BigDecimal settledCreatorAmount,
            List<AssetResponse> recentAssets
    ) {
    }
}
