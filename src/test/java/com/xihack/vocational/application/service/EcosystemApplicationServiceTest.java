package com.xihack.vocational.application.service;

import com.xihack.vocational.application.command.CreateContentAssetCommand;
import com.xihack.vocational.application.command.CreateDistributionCommand;
import com.xihack.vocational.application.command.CreateSettlementCommand;
import com.xihack.vocational.application.port.out.CopyrightRegistry;
import com.xihack.vocational.application.port.out.LlmGateway;
import com.xihack.vocational.domain.model.EcosystemContentAsset;
import com.xihack.vocational.domain.model.EcosystemSettlement;
import com.xihack.vocational.domain.model.McnDistributionLink;
import com.xihack.vocational.domain.model.TrainingScenario;
import com.xihack.vocational.domain.repository.EcosystemContentAssetRepository;
import com.xihack.vocational.domain.repository.EcosystemSettlementRepository;
import com.xihack.vocational.domain.repository.McnDistributionRepository;
import com.xihack.vocational.domain.repository.TrainingScenarioRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * P6 内容生态应用服务测试。
 */
class EcosystemApplicationServiceTest {

    private final TrainingScenarioRepository scenarioRepository = mock(TrainingScenarioRepository.class);
    private final EcosystemContentAssetRepository assetRepository = mock(EcosystemContentAssetRepository.class);
    private final McnDistributionRepository distributionRepository = mock(McnDistributionRepository.class);
    private final EcosystemSettlementRepository settlementRepository = mock(EcosystemSettlementRepository.class);
    private final LlmGateway llmGateway = mock(LlmGateway.class);
    private final CopyrightRegistry copyrightRegistry = mock(CopyrightRegistry.class);
    private final EcosystemApplicationService service = new EcosystemApplicationService(
            scenarioRepository,
            assetRepository,
            distributionRepository,
            settlementRepository,
            llmGateway,
            copyrightRegistry
    );

    @Test
    void createAssetShouldGenerateHashableMultilingualContent() {
        TrainingScenario scenario = new TrainingScenario(1L, "顾客投诉处理", "零售客服", "完成诉求确认", "小安");
        when(scenarioRepository.findEnabledById(1L)).thenReturn(Optional.of(scenario));
        when(llmGateway.generatePresentation(any())).thenReturn(
                new LlmGateway.PresentationResult("Hello, welcome to the practice.", "MiniMax-M2.7")
        );
        when(assetRepository.save(any(EcosystemContentAsset.class))).thenAnswer(invocation -> {
            EcosystemContentAsset source = invocation.getArgument(0);
            return new EcosystemContentAsset(
                    8L,
                    source.scenarioId(),
                    source.name(),
                    source.locale(),
                    source.channel(),
                    source.deliveryMode(),
                    source.scriptText(),
                    source.contentHash(),
                    source.copyrightStatus(),
                    source.copyrightTxId(),
                    source.createdAt()
            );
        });

        EcosystemContentAsset asset = service.createAsset(new CreateContentAssetCommand(
                1L, "客服英文脚本", "en-US", "SHORT_VIDEO", "OFFLINE_CENTER"
        ));

        assertThat(asset.id()).isEqualTo(8L);
        assertThat(asset.locale()).isEqualTo("en-US");
        assertThat(asset.contentHash()).hasSize(64);
        assertThat(asset.copyrightStatus()).isEqualTo("NOT_REGISTERED");
    }

    @Test
    void settlementShouldSplitCreatorAmountByCommissionRate() {
        EcosystemContentAsset asset = new EcosystemContentAsset(
                8L, 1L, "脚本", "zh-CN", "COURSE", "OFFLINE_CENTER", "内容", "hash",
                "REGISTERED", "tx", LocalDateTime.now()
        );
        McnDistributionLink link = new McnDistributionLink(
                12L, 8L, "示范达人", "MCN", "XH-8-demo", BigDecimal.valueOf(12.5), 0, 0, LocalDateTime.now()
        );
        when(assetRepository.findById(8L)).thenReturn(Optional.of(asset));
        when(distributionRepository.findById(12L)).thenReturn(Optional.of(link));
        when(settlementRepository.save(any(EcosystemSettlement.class))).thenAnswer(invocation -> invocation.getArgument(0));

        EcosystemSettlement settlement = service.settle(new CreateSettlementCommand(12L, BigDecimal.valueOf(199.90)));

        assertThat(settlement.creatorAmount()).isEqualByComparingTo("24.99");
        assertThat(settlement.platformPoints()).isEqualByComparingTo("174.91");
        assertThat(settlement.status()).isEqualTo("READY");
    }
}
