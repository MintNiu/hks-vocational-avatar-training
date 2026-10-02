package com.xihack.vocational.application.service;

import com.xihack.vocational.application.command.CreateTrainingSessionCommand;
import com.xihack.vocational.application.port.out.LlmGateway;
import com.xihack.vocational.domain.model.EvaluationReport;
import com.xihack.vocational.domain.model.FacialMonitoringEvent;
import com.xihack.vocational.domain.model.TrainingSession;
import com.xihack.vocational.domain.model.SessionStatus;
import com.xihack.vocational.domain.repository.EvaluationReportRepository;
import com.xihack.vocational.domain.repository.TrainingScenarioRepository;
import com.xihack.vocational.domain.repository.TrainingSessionRepository;
import com.xihack.vocational.domain.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 实训应用服务测试。
 */
class TrainingSessionApplicationServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final TrainingScenarioRepository scenarioRepository = mock(TrainingScenarioRepository.class);
    private final TrainingSessionRepository sessionRepository = mock(TrainingSessionRepository.class);
    private final EvaluationReportRepository reportRepository = mock(EvaluationReportRepository.class);
    private final LlmGateway llmGateway = mock(LlmGateway.class);
    private final TrainingSessionApplicationService service = new TrainingSessionApplicationService(
            userRepository,
            scenarioRepository,
            sessionRepository,
            reportRepository,
            llmGateway
    );

    @Test
    void evaluateShouldReturnExistingReportWithoutCallingModelAgain() {
        EvaluationReport existing = new EvaluationReport(
                9L,
                11L,
                Map.of(
                        "requirement_understanding", BigDecimal.valueOf(80),
                        "communication", BigDecimal.valueOf(80),
                        "service_attitude", BigDecimal.valueOf(80),
                        "conversion_ability", BigDecimal.valueOf(70)
                ),
                BigDecimal.valueOf(77.5),
                List.of("保持主动确认诉求"),
                "MiniMax-M2.7",
                "rubric-v1",
                LocalDateTime.of(2026, 10, 2, 13, 30)
        );
        TrainingSession session = TrainingSession.restore(
                11L,
                1L,
                2L,
                SessionStatus.COMPLETED,
                LocalDateTime.of(2026, 10, 2, 12, 56),
                LocalDateTime.of(2026, 10, 2, 12, 57)
        );
        when(sessionRepository.findById(11L)).thenReturn(Optional.of(session));
        when(reportRepository.findLatestBySessionId(11L)).thenReturn(Optional.of(existing));

        EvaluationReport actual = service.evaluate(11L);

        assertThat(actual).isSameAs(existing);
        verify(llmGateway, never()).evaluate(org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void evaluateShouldApplyMonitoringPenaltyEvenlyAndRecordFeedback() {
        TrainingSession session = TrainingSession.restore(
                12L,
                1L,
                2L,
                SessionStatus.ACTIVE,
                LocalDateTime.of(2026, 10, 2, 12, 56),
                null
        );
        LlmGateway.EvaluationResult evaluationResult = new LlmGateway.EvaluationResult(
                Map.of(
                        "requirement_understanding", BigDecimal.valueOf(80),
                        "communication", BigDecimal.valueOf(80),
                        "service_attitude", BigDecimal.valueOf(80),
                        "conversion_ability", BigDecimal.valueOf(80)
                ),
                List.of("建议先确认客户需求"),
                "mock-demo-model",
                "rubric-v1"
        );
        when(sessionRepository.findById(12L)).thenReturn(Optional.of(session));
        when(reportRepository.findLatestBySessionId(12L)).thenReturn(Optional.empty());
        when(sessionRepository.findMessages(12L)).thenReturn(List.of());
        when(llmGateway.evaluate(List.of())).thenReturn(evaluationResult);
        when(reportRepository.save(org.mockito.ArgumentMatchers.any(EvaluationReport.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EvaluationReport actual = service.evaluate(12L, List.of(
                new FacialMonitoringEvent(
                        "NEGATIVE_EMOTION",
                        "皱眉",
                        BigDecimal.valueOf(6),
                        LocalDateTime.of(2026, 10, 2, 13, 1)
                ),
                new FacialMonitoringEvent(
                        "LOOK_AWAY",
                        "视线偏移",
                        BigDecimal.valueOf(30),
                        LocalDateTime.of(2026, 10, 2, 13, 2)
                )
        ));

        assertThat(actual.scores().get("requirement_understanding")).isEqualByComparingTo(BigDecimal.valueOf(75));
        assertThat(actual.scores().get("communication")).isEqualByComparingTo(BigDecimal.valueOf(75));
        assertThat(actual.scores().get("service_attitude")).isEqualByComparingTo(BigDecimal.valueOf(75));
        assertThat(actual.scores().get("conversion_ability")).isEqualByComparingTo(BigDecimal.valueOf(75));
        assertThat(actual.totalScore()).isEqualByComparingTo(BigDecimal.valueOf(75));
        assertThat(actual.feedback())
                .contains("面部状态记录：皱眉（NEGATIVE_EMOTION），扣除 6.00 分，发生于 2026-10-02T13:01")
                .contains("面部状态记录：视线偏移（LOOK_AWAY），扣除 30.00 分，发生于 2026-10-02T13:02");
    }

    @Test
    void evaluateShouldNeverReduceDimensionBelowZero() {
        TrainingSession session = TrainingSession.restore(
                13L,
                1L,
                2L,
                SessionStatus.ACTIVE,
                LocalDateTime.of(2026, 10, 2, 12, 56),
                null
        );
        LlmGateway.EvaluationResult evaluationResult = new LlmGateway.EvaluationResult(
                Map.of(
                        "requirement_understanding", BigDecimal.valueOf(3),
                        "communication", BigDecimal.valueOf(3),
                        "service_attitude", BigDecimal.valueOf(3),
                        "conversion_ability", BigDecimal.valueOf(3)
                ),
                List.of(),
                "mock-demo-model",
                "rubric-v1"
        );
        when(sessionRepository.findById(13L)).thenReturn(Optional.of(session));
        when(reportRepository.findLatestBySessionId(13L)).thenReturn(Optional.empty());
        when(sessionRepository.findMessages(13L)).thenReturn(List.of());
        when(llmGateway.evaluate(List.of())).thenReturn(evaluationResult);
        when(reportRepository.save(org.mockito.ArgumentMatchers.any(EvaluationReport.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EvaluationReport actual = service.evaluate(13L, List.of(
                new FacialMonitoringEvent(
                        "NEGATIVE_EMOTION",
                        "明显负面表情",
                        BigDecimal.valueOf(20),
                        LocalDateTime.of(2026, 10, 2, 13, 1)
                )
        ));

        assertThat(actual.scores().values()).allMatch(score -> score.compareTo(BigDecimal.ZERO) >= 0);
        assertThat(actual.totalScore()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void childLearningSessionShouldRecordMonitoringEventWithoutPenalty() {
        TrainingSession session = TrainingSession.start(
                14L,
                1L,
                5L,
                99L,
                LocalDateTime.of(2026, 10, 2, 12, 56)
        );
        LlmGateway.EvaluationResult evaluationResult = new LlmGateway.EvaluationResult(
                Map.of(
                        "requirement_understanding", BigDecimal.valueOf(80),
                        "communication", BigDecimal.valueOf(80),
                        "service_attitude", BigDecimal.valueOf(80),
                        "conversion_ability", BigDecimal.valueOf(80)
                ),
                List.of("鼓励幼儿继续表达"),
                "mock-demo-model",
                "rubric-v1"
        );
        when(sessionRepository.findById(14L)).thenReturn(Optional.of(session));
        when(reportRepository.findLatestBySessionId(14L)).thenReturn(Optional.empty());
        when(sessionRepository.findMessages(14L)).thenReturn(List.of());
        when(llmGateway.evaluate(List.of())).thenReturn(evaluationResult);
        when(reportRepository.save(org.mockito.ArgumentMatchers.any(EvaluationReport.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EvaluationReport actual = service.evaluate(14L, List.of(
                new FacialMonitoringEvent(
                        "BODY_NOT_DETECTED",
                        "短暂离开镜头",
                        BigDecimal.valueOf(20),
                        LocalDateTime.of(2026, 10, 2, 13, 1)
                )
        ));

        assertThat(actual.totalScore()).isEqualByComparingTo(BigDecimal.valueOf(80));
        assertThat(actual.scores().values()).allMatch(score -> score.compareTo(BigDecimal.valueOf(80)) == 0);
        assertThat(actual.feedback())
                .contains("课堂异常动作记录：短暂离开镜头（BODY_NOT_DETECTED），仅记录不扣分，发生于 2026-10-02T13:01");
    }
}
