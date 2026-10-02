package com.xihack.vocational.interfaces.rest.training;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class TrainingSessionRestDto {

    private TrainingSessionRestDto() {
    }

    public record CreateRequest(
            @NotNull Long userId,
            @NotNull Long scenarioId,
            Long childId
    ) {
    }

    public record MessageRequest(
            @NotBlank String content,
            String inputType
    ) {
    }

    /**
     * 评估请求。请求体可省略，以兼容原有无监测数据的评估调用。
     */
    public record EvaluationRequest(
            List<FacialMonitoringEventRequest> monitoringEvents
    ) {
    }

    /**
     * 前端面部状态监测事件 DTO。
     */
    public record FacialMonitoringEventRequest(
            String eventType,
            String label,
            BigDecimal penalty,
            LocalDateTime occurredAt
    ) {
    }

    public record SessionResponse(
            Long id,
            Long userId,
            Long scenarioId,
            Long childId,
            String status,
            LocalDateTime startedAt,
            LocalDateTime completedAt
    ) {
    }

    public record MessageResponse(
            Long id,
            Long sessionId,
            String speaker,
            String inputType,
            String content,
            LocalDateTime createdAt
    ) {
    }

    public record EvaluationResponse(
            Long sessionId,
            BigDecimal requirementUnderstanding,
            BigDecimal communication,
            BigDecimal serviceAttitude,
            BigDecimal conversionAbility,
            BigDecimal totalScore,
            List<String> feedback,
            String modelName,
            String rubricVersion,
            LocalDateTime createdAt
    ) {
    }
}
