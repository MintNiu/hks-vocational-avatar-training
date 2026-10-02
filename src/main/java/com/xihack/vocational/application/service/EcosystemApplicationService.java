package com.xihack.vocational.application.service;

import com.xihack.vocational.application.command.CreateContentAssetCommand;
import com.xihack.vocational.application.command.CreateDistributionCommand;
import com.xihack.vocational.application.command.CreateSettlementCommand;
import com.xihack.vocational.application.port.out.CopyrightRegistry;
import com.xihack.vocational.application.port.out.LlmGateway;
import com.xihack.vocational.common.BusinessException;
import com.xihack.vocational.common.ErrorCode;
import com.xihack.vocational.domain.model.EcosystemContentAsset;
import com.xihack.vocational.domain.model.EcosystemOverview;
import com.xihack.vocational.domain.model.EcosystemSettlement;
import com.xihack.vocational.domain.model.McnDistributionLink;
import com.xihack.vocational.domain.model.TrainingScenario;
import com.xihack.vocational.domain.repository.EcosystemContentAssetRepository;
import com.xihack.vocational.domain.repository.EcosystemSettlementRepository;
import com.xihack.vocational.domain.repository.McnDistributionRepository;
import com.xihack.vocational.domain.repository.TrainingScenarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

/**
 * P6 生态工作台应用服务。
 *
 * <p>编排数字人内容生成、版权确权、MCN 分发和平台权益结算四个可演示闭环。</p>
 */
@Service
public class EcosystemApplicationService {

    private final TrainingScenarioRepository scenarioRepository;
    private final EcosystemContentAssetRepository assetRepository;
    private final McnDistributionRepository distributionRepository;
    private final EcosystemSettlementRepository settlementRepository;
    private final LlmGateway llmGateway;
    private final CopyrightRegistry copyrightRegistry;

    public EcosystemApplicationService(
            TrainingScenarioRepository scenarioRepository,
            EcosystemContentAssetRepository assetRepository,
            McnDistributionRepository distributionRepository,
            EcosystemSettlementRepository settlementRepository,
            LlmGateway llmGateway,
            CopyrightRegistry copyrightRegistry
    ) {
        this.scenarioRepository = scenarioRepository;
        this.assetRepository = assetRepository;
        this.distributionRepository = distributionRepository;
        this.settlementRepository = settlementRepository;
        this.llmGateway = llmGateway;
        this.copyrightRegistry = copyrightRegistry;
    }

    /**
     * 生成数字人自动讲解/销售内容资产。
     *
     * @param command 创建命令
     * @return 已落库的内容资产
     */
    @Transactional
    public EcosystemContentAsset createAsset(CreateContentAssetCommand command) {
        TrainingScenario scenario = scenarioRepository.findEnabledById(command.scenarioId())
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "实训场景不存在或已停用"
                ));
        String locale = normalize(command.locale(), "zh-CN");
        String channel = normalize(command.channel(), "COURSE");
        String deliveryMode = normalize(command.deliveryMode(), "OFFLINE_CENTER");
        LlmGateway.PresentationResult presentation = llmGateway.generatePresentation(
                new LlmGateway.PresentationContext(
                        scenario.name(),
                        scenario.jobRole(),
                        scenario.objective(),
                        locale,
                        channel,
                        deliveryMode
                )
        );
        String script = presentation.content().trim();
        if (script.isBlank()) {
            throw new BusinessException(ErrorCode.BUSINESS_ERROR, "数字人未生成有效讲解内容");
        }
        String name = command.name() == null || command.name().isBlank()
                ? scenario.name() + "·数字人讲解"
                : command.name().trim();
        String contentHash = sha256(
                scenario.id() + "|" + name + "|" + locale + "|" + channel + "|" + script + "|" + UUID.randomUUID()
        );
        return assetRepository.save(new EcosystemContentAsset(
                null,
                scenario.id(),
                name,
                locale,
                channel,
                deliveryMode,
                script,
                contentHash,
                "NOT_REGISTERED",
                null,
                LocalDateTime.now()
        ));
    }

    /**
     * 对内容资产执行一键版权登记。
     *
     * @param assetId 内容资产编号
     * @return 更新后的资产
     */
    @Transactional
    public EcosystemContentAsset registerCopyright(Long assetId) {
        EcosystemContentAsset asset = findAsset(assetId);
        if ("REGISTERED".equals(asset.copyrightStatus())) {
            return asset;
        }
        CopyrightRegistry.Registration registration = copyrightRegistry.register(asset.contentHash());
        asset.registerCopyright(registration.transactionId());
        return assetRepository.updateCopyright(asset);
    }

    /**
     * 创建 MCN 达人分发链接。
     *
     * @param command 分发命令
     * @return 分发链接
     */
    @Transactional
    public McnDistributionLink createDistribution(CreateDistributionCommand command) {
        EcosystemContentAsset asset = findAsset(command.assetId());
        if (!"REGISTERED".equals(asset.copyrightStatus())) {
            throw new BusinessException(ErrorCode.BUSINESS_ERROR, "请先完成内容版权确权，再创建分发链接");
        }
        BigDecimal commissionRate = command.commissionRate() == null
                ? BigDecimal.TEN
                : command.commissionRate();
        if (commissionRate.compareTo(BigDecimal.ZERO) < 0
                || commissionRate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "佣金比例必须在 0 到 100 之间");
        }
        if (command.creatorName() == null || command.creatorName().isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "达人名称不能为空");
        }
        String channel = normalize(command.channel(), asset.channel());
        String code = "XH-" + asset.id() + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        return distributionRepository.save(new McnDistributionLink(
                null,
                asset.id(),
                command.creatorName().trim(),
                channel,
                code,
                commissionRate.setScale(2, RoundingMode.HALF_UP),
                0,
                0,
                LocalDateTime.now()
        ));
    }

    /**
     * 生成一次可审计的权益结算记录。
     *
     * @param command 结算命令
     * @return 结算记录
     */
    @Transactional
    public EcosystemSettlement settle(CreateSettlementCommand command) {
        McnDistributionLink link = distributionRepository.findById(command.distributionId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "分发链接不存在"));
        if (command.grossAmount() == null || command.grossAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "结算金额必须大于 0");
        }
        BigDecimal grossAmount = command.grossAmount().setScale(2, RoundingMode.HALF_UP);
        BigDecimal creatorAmount = grossAmount.multiply(link.commissionRate())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal platformPoints = grossAmount.subtract(creatorAmount).max(BigDecimal.ZERO);
        return settlementRepository.save(new EcosystemSettlement(
                null,
                link.id(),
                grossAmount,
                creatorAmount,
                platformPoints,
                "READY",
                LocalDateTime.now()
        ));
    }

    @Transactional(readOnly = true)
    public EcosystemOverview overview() {
        return assetRepository.overview();
    }

    @Transactional(readOnly = true)
    public EcosystemContentAsset asset(Long assetId) {
        return findAsset(assetId);
    }

    private EcosystemContentAsset findAsset(Long assetId) {
        return assetRepository.findById(assetId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "内容资产不存在"));
    }

    private String normalize(String value, String fallback) {
        return value == null || value.isBlank()
                ? fallback
                : value.trim().toUpperCase(Locale.ROOT).equals("EN-US") ? "en-US" : value.trim();
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前运行环境不支持 SHA-256", exception);
        }
    }
}
