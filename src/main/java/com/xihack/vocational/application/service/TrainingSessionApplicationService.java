package com.xihack.vocational.application.service;

import com.xihack.vocational.application.command.CreateTrainingSessionCommand;
import com.xihack.vocational.application.command.SendTrainingMessageCommand;
import com.xihack.vocational.application.port.in.TrainingSessionUseCase;
import com.xihack.vocational.application.port.out.LlmGateway;
import com.xihack.vocational.common.BusinessException;
import com.xihack.vocational.common.ErrorCode;
import com.xihack.vocational.domain.model.ConversationMessage;
import com.xihack.vocational.domain.model.EvaluationReport;
import com.xihack.vocational.domain.model.FacialMonitoringEvent;
import com.xihack.vocational.domain.model.InputType;
import com.xihack.vocational.domain.model.Speaker;
import com.xihack.vocational.domain.model.TrainingScenario;
import com.xihack.vocational.domain.model.TrainingSession;
import com.xihack.vocational.domain.repository.EvaluationReportRepository;
import com.xihack.vocational.domain.repository.TrainingScenarioRepository;
import com.xihack.vocational.domain.repository.TrainingSessionRepository;
import com.xihack.vocational.domain.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 实训会话应用服务，编排领域对象、仓储和 AI 能力。
 */
@Service
public class TrainingSessionApplicationService implements TrainingSessionUseCase {

    private static final BigDecimal MAX_MONITORING_PENALTY = BigDecimal.valueOf(20);
    private static final int MAX_MESSAGE_LENGTH = 2000;
    private static final List<String> SCORE_DIMENSIONS = List.of(
            "requirement_understanding",
            "communication",
            "service_attitude",
            "conversion_ability"
    );

    private final UserRepository userRepository;
    private final TrainingScenarioRepository scenarioRepository;
    private final TrainingSessionRepository sessionRepository;
    private final EvaluationReportRepository reportRepository;
    private final LlmGateway llmGateway;

    public TrainingSessionApplicationService(
            UserRepository userRepository,
            TrainingScenarioRepository scenarioRepository,
            TrainingSessionRepository sessionRepository,
            EvaluationReportRepository reportRepository,
            LlmGateway llmGateway
    ) {
        this.userRepository = userRepository;
        this.scenarioRepository = scenarioRepository;
        this.sessionRepository = sessionRepository;
        this.reportRepository = reportRepository;
        this.llmGateway = llmGateway;
    }

    @Override
    @Transactional
    /**
     * 创建实训会话。
     *
     * @param command 创建命令
     * @return 新建会话
     */
    public TrainingSession create(CreateTrainingSessionCommand command) {
        if (!userRepository.existsById(command.userId())) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "学员不存在");
        }
        if (scenarioRepository.findEnabledById(command.scenarioId()).isEmpty()) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "实训场景不存在或已停用");
        }
        TrainingSession session = TrainingSession.start(
                null,
                command.userId(),
                command.scenarioId(),
                command.childId(),
                LocalDateTime.now()
        );
        return sessionRepository.save(session);
    }

    @Override
    @Transactional
    /**
     * 保存学员消息并生成数字人回复。
     *
     * @param command 发送消息命令
     * @return 最新的数字人消息
     */
    public ConversationMessage sendMessage(SendTrainingMessageCommand command) {
        String content = validateMessageContent(command.content());
        TrainingSession session = findSession(command.sessionId());
        if (!session.isActive()) {
            throw new BusinessException(ErrorCode.BUSINESS_ERROR, "该实训已结束");
        }
        TrainingScenario scenario = scenarioRepository.findEnabledById(session.getScenarioId())
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "实训场景不存在或已停用"
                ));
        InputType inputType = parseInputType(command.inputType());
        ConversationMessage userMessage = new ConversationMessage(
                null,
                session.getId(),
                Speaker.USER,
                inputType,
                content,
                LocalDateTime.now()
        );
        sessionRepository.saveMessage(userMessage);

        LlmGateway.AvatarReply reply = llmGateway.reply(new LlmGateway.ReplyContext(
                scenario.name(),
                scenario.objective(),
                sessionRepository.findMessages(session.getId()),
                content
        ));
        sessionRepository.saveMessage(new ConversationMessage(
                null,
                session.getId(),
                Speaker.AVATAR,
                InputType.TEXT,
                reply.content(),
                LocalDateTime.now()
        ));
        List<ConversationMessage> messages = sessionRepository.findMessages(session.getId());
        return messages.get(messages.size() - 1);
    }

    @Override
    @Transactional
    /**
     * 完成会话并生成评分报告。
     *
     * @param sessionId 会话编号
     * @return 评分报告
     */
    public EvaluationReport evaluate(Long sessionId) {
        return evaluate(sessionId, List.of());
    }

    @Override
    @Transactional
    /**
     * 完成会话并生成评分报告，结合面部监测事件进行扣分。
     *
     * @param sessionId 会话编号
     * @param monitoringEvents 面部监测事件，可为空
     * @return 评分报告
     */
    public EvaluationReport evaluate(Long sessionId, List<FacialMonitoringEvent> monitoringEvents) {
        TrainingSession session = findSession(sessionId);
        // 评分接口需要幂等，避免用户重复点击造成多条报告和重复统计。
        java.util.Optional<EvaluationReport> existingReport = reportRepository.findLatestBySessionId(sessionId);
        if (existingReport.isPresent()) {
            boolean childLearningSession = session.getChildId() != null || Long.valueOf(5L).equals(session.getScenarioId());
            return childLearningSession ? maskChildScores(existingReport.get()) : existingReport.get();
        }
        if (session.isActive()) {
            session.complete(LocalDateTime.now());
            sessionRepository.update(session);
        }
        LlmGateway.EvaluationResult result = llmGateway.evaluate(
                sessionRepository.findMessages(sessionId)
        );
        List<FacialMonitoringEvent> events = monitoringEvents == null
                ? List.of()
                : monitoringEvents.stream().filter(java.util.Objects::nonNull).toList();
        // 幼教会话只记录异常动作，不能把幼儿的课堂行为折算成能力扣分。
        // childId 是幼教会话的显式关联；场景 5 作为历史数据的兼容判断。
        boolean childLearningSession = session.getChildId() != null || Long.valueOf(5L).equals(session.getScenarioId());
        Map<String, BigDecimal> adjustedScores = childLearningSession
                ? adjustScores(result.scores(), List.of())
                : adjustScores(result.scores(), events);
        List<String> feedback = new ArrayList<>(result.feedback());
        events.stream()
                .map(event -> formatMonitoringFeedback(event, childLearningSession))
                .forEach(feedback::add);
        // 幼儿课堂只记录异常动作和教师反馈，不生成能力评分，避免把幼儿行为纳入企业培训评分口径。
        BigDecimal totalScore = childLearningSession ? null : adjustedScores.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(adjustedScores.size()), 2, RoundingMode.HALF_UP);
        Map<String, BigDecimal> reportScores = childLearningSession ? Collections.emptyMap() : adjustedScores;
        EvaluationReport report = new EvaluationReport(
                null,
                sessionId,
                reportScores,
                totalScore,
                feedback,
                result.modelName(),
                result.rubricVersion(),
                LocalDateTime.now()
        );
        return reportRepository.save(report);
    }

    /**
     * 将面部事件扣分均匀分摊到四个评分维度，并限制总扣分上限。
     */
    private Map<String, BigDecimal> adjustScores(
            Map<String, BigDecimal> originalScores,
            List<FacialMonitoringEvent> events
    ) {
        BigDecimal totalPenalty = events.stream()
                .map(FacialMonitoringEvent::penalty)
                .filter(java.util.Objects::nonNull)
                .filter(penalty -> penalty.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .min(MAX_MONITORING_PENALTY);
        BigDecimal penaltyPerDimension = totalPenalty
                .divide(BigDecimal.valueOf(SCORE_DIMENSIONS.size()), 2, RoundingMode.HALF_UP);

        Map<String, BigDecimal> adjustedScores = new HashMap<>(originalScores);
        SCORE_DIMENSIONS.forEach(dimension -> {
            BigDecimal score = originalScores.get(dimension);
            if (score != null) {
                adjustedScores.put(
                        dimension,
                        score.subtract(penaltyPerDimension)
                                .max(BigDecimal.ZERO)
                                .setScale(2, RoundingMode.HALF_UP)
                );
            }
        });
        return Map.copyOf(adjustedScores);
    }

    private String formatMonitoringFeedback(FacialMonitoringEvent event, boolean childLearningSession) {
        String eventType = event.eventType() == null ? "UNKNOWN" : event.eventType();
        String label = event.label() == null ? "未标注状态" : event.label();
        BigDecimal penalty = event.penalty() == null
                ? BigDecimal.ZERO
                : event.penalty().max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        String occurredAt = event.occurredAt() == null ? "未记录时间" : event.occurredAt().toString();
        if (childLearningSession) {
            return "课堂异常动作记录：" + label + "（" + eventType + "），仅记录不扣分，发生于 " + occurredAt;
        }
        return "面部状态记录：" + label + "（" + eventType + "），扣除 " + penalty
                + " 分，发生于 " + occurredAt;
    }

    @Override
    @Transactional(readOnly = true)
    /**
     * 查询已生成的最新学习报告。
     *
     * @param sessionId 实训会话编号
     * @return 学习报告
     */
    public EvaluationReport getReport(Long sessionId) {
        TrainingSession session = findSession(sessionId);
        boolean childLearningSession = session.getChildId() != null || Long.valueOf(5L).equals(session.getScenarioId());
        return reportRepository.findLatestBySessionId(sessionId)
                .map(report -> childLearningSession ? maskChildScores(report) : report)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "该实训还没有生成评分报告"
                ));
    }

    /**
     * 兼容历史数据：幼儿报告即使数据库中存在早期评分，也统一按“仅记录、不评分”返回。
     */
    private EvaluationReport maskChildScores(EvaluationReport report) {
        return new EvaluationReport(
                report.id(),
                report.sessionId(),
                Collections.emptyMap(),
                null,
                report.feedback(),
                report.modelName(),
                report.rubricVersion(),
                report.createdAt()
        );
    }

    private TrainingSession findSession(Long sessionId) {
        return sessionRepository.findById(sessionId)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "实训记录不存在"
                ));
    }

    private InputType parseInputType(String inputType) {
        if (inputType == null || inputType.isBlank()) {
            return InputType.TEXT;
        }
        try {
            return InputType.valueOf(inputType.trim().toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "不支持的输入类型");
        }
    }

    /**
     * 统一校验文本入口，避免空消息和超长内容进入模型，导致无意义调用或上下文膨胀。
     */
    private String validateMessageContent(String content) {
        if (content == null || content.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "消息内容不能为空");
        }
        String normalized = content.strip();
        if (normalized.length() > MAX_MESSAGE_LENGTH) {
            throw new BusinessException(
                    ErrorCode.INVALID_PARAMETER,
                    "消息内容不能超过" + MAX_MESSAGE_LENGTH + "个字符"
            );
        }
        return normalized;
    }
}
