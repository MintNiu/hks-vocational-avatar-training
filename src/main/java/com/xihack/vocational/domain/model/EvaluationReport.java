package com.xihack.vocational.domain.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record EvaluationReport(
        Long id,
        Long sessionId,
        Map<String, BigDecimal> scores,
        BigDecimal totalScore,
        List<String> feedback,
        String modelName,
        String rubricVersion,
        LocalDateTime createdAt
) {
}
