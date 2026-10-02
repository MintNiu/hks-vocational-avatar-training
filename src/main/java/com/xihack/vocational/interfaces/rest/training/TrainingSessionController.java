package com.xihack.vocational.interfaces.rest.training;

import com.xihack.vocational.application.command.CreateTrainingSessionCommand;
import com.xihack.vocational.application.command.SendTrainingMessageCommand;
import com.xihack.vocational.application.port.in.TrainingSessionUseCase;
import com.xihack.vocational.common.ApiResponse;
import com.xihack.vocational.domain.model.ConversationMessage;
import com.xihack.vocational.domain.model.EvaluationReport;
import com.xihack.vocational.domain.model.FacialMonitoringEvent;
import com.xihack.vocational.domain.model.TrainingSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 实训会话 REST 适配器，仅负责协议转换和应用服务调用。
 */
@RestController
@RequestMapping("/api/v1/training-sessions")
public class TrainingSessionController {

    private final TrainingSessionUseCase trainingSessionUseCase;

    public TrainingSessionController(TrainingSessionUseCase trainingSessionUseCase) {
        this.trainingSessionUseCase = trainingSessionUseCase;
    }

    @PostMapping
    /**
     * 创建实训会话。
     *
     * @param request 请求参数
     * @return 会话响应
     */
    public ApiResponse<TrainingSessionRestDto.SessionResponse> create(
            @Valid @RequestBody TrainingSessionRestDto.CreateRequest request
    ) {
        TrainingSession session = trainingSessionUseCase.create(
                new CreateTrainingSessionCommand(request.userId(), request.scenarioId(), request.childId())
        );
        return ApiResponse.ok(toSessionResponse(session));
    }

    @PostMapping("/{sessionId}/messages")
    /**
     * 接收学员消息并返回数字人回复。
     *
     * @param sessionId 会话编号
     * @param request 消息请求
     * @return 消息响应
     */
    public ApiResponse<TrainingSessionRestDto.MessageResponse> sendMessage(
            @PathVariable Long sessionId,
            @Valid @RequestBody TrainingSessionRestDto.MessageRequest request
    ) {
        ConversationMessage message = trainingSessionUseCase.sendMessage(
                new SendTrainingMessageCommand(sessionId, request.content(), request.inputType())
        );
        return ApiResponse.ok(toMessageResponse(message));
    }

    @PostMapping("/{sessionId}/evaluate")
    /**
     * 完成会话并生成评分报告。
     *
     * @param sessionId 会话编号
     * @return 评分响应
     */
    public ApiResponse<TrainingSessionRestDto.EvaluationResponse> evaluate(
            @PathVariable Long sessionId,
            @RequestBody(required = false) TrainingSessionRestDto.EvaluationRequest request
    ) {
        EvaluationReport report = trainingSessionUseCase.evaluate(
                sessionId,
                toMonitoringEvents(request)
        );
        return ApiResponse.ok(toEvaluationResponse(report));
    }

    private List<FacialMonitoringEvent> toMonitoringEvents(TrainingSessionRestDto.EvaluationRequest request) {
        if (request == null || request.monitoringEvents() == null) {
            return List.of();
        }
        return request.monitoringEvents().stream()
                .map(event -> new FacialMonitoringEvent(
                        event.eventType(),
                        event.label(),
                        event.penalty(),
                        event.occurredAt()
                ))
                .toList();
    }

    /**
     * 查询已生成的最新评分报告。
     *
     * @param sessionId 会话编号
     * @return 评分报告
     */
    @GetMapping("/{sessionId}/report")
    public ApiResponse<TrainingSessionRestDto.EvaluationResponse> report(
            @PathVariable Long sessionId
    ) {
        return ApiResponse.ok(toEvaluationResponse(trainingSessionUseCase.getReport(sessionId)));
    }

    private TrainingSessionRestDto.SessionResponse toSessionResponse(TrainingSession session) {
        return new TrainingSessionRestDto.SessionResponse(
                session.getId(),
                session.getUserId(),
                session.getScenarioId(),
                session.getChildId(),
                session.getStatus().name(),
                session.getStartedAt(),
                session.getCompletedAt()
        );
    }

    private TrainingSessionRestDto.MessageResponse toMessageResponse(ConversationMessage message) {
        return new TrainingSessionRestDto.MessageResponse(
                message.id(),
                message.sessionId(),
                message.speaker().name(),
                message.inputType().name(),
                message.content(),
                message.createdAt()
        );
    }

    private TrainingSessionRestDto.EvaluationResponse toEvaluationResponse(EvaluationReport report) {
        return new TrainingSessionRestDto.EvaluationResponse(
                report.sessionId(),
                report.scores().get("requirement_understanding"),
                report.scores().get("communication"),
                report.scores().get("service_attitude"),
                report.scores().get("conversion_ability"),
                report.totalScore(),
                report.feedback(),
                report.modelName(),
                report.rubricVersion(),
                report.createdAt()
        );
    }
}
