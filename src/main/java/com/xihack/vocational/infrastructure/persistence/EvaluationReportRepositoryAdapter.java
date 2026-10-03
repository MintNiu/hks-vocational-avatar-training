package com.xihack.vocational.infrastructure.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xihack.vocational.domain.model.EvaluationReport;
import com.xihack.vocational.domain.repository.EvaluationReportRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@Repository
public class EvaluationReportRepositoryAdapter implements EvaluationReportRepository {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public EvaluationReportRepositoryAdapter(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public EvaluationReport save(EvaluationReport report) {
        try {
            String feedbackJson = objectMapper.writeValueAsString(report.feedback());
            jdbcTemplate.update(
                    "INSERT INTO evaluation_reports(" +
                            "session_id, requirement_understanding, communication, service_attitude, " +
                            "conversion_ability, total_score, feedback_json, model_name, rubric_version" +
                            ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    report.sessionId(),
                    report.scores().get("requirement_understanding"),
                    report.scores().get("communication"),
                    report.scores().get("service_attitude"),
                    report.scores().get("conversion_ability"),
                    report.totalScore(),
                    feedbackJson,
                    report.modelName(),
                    report.rubricVersion()
            );
            return report;
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("评分反馈序列化失败", exception);
        }
    }

    @Override
    public Optional<EvaluationReport> findLatestBySessionId(Long sessionId) {
        return jdbcTemplate.query(
                "SELECT id, session_id, requirement_understanding, communication, service_attitude, " +
                        "conversion_ability, total_score, feedback_json, model_name, rubric_version, created_at " +
                        "FROM evaluation_reports WHERE session_id = ? ORDER BY id DESC LIMIT 1",
                (resultSet, rowNum) -> {
                    try {
                        List<String> feedback = objectMapper.readValue(
                                resultSet.getString("feedback_json"),
                                new TypeReference<>() {
                                }
                        );
                        Map<String, BigDecimal> scores = new HashMap<>();
                        putScore(scores, "requirement_understanding", resultSet.getBigDecimal("requirement_understanding"));
                        putScore(scores, "communication", resultSet.getBigDecimal("communication"));
                        putScore(scores, "service_attitude", resultSet.getBigDecimal("service_attitude"));
                        putScore(scores, "conversion_ability", resultSet.getBigDecimal("conversion_ability"));
                        return new EvaluationReport(
                                resultSet.getLong("id"),
                                resultSet.getLong("session_id"),
                                scores,
                                resultSet.getBigDecimal("total_score"),
                                feedback,
                                resultSet.getString("model_name"),
                                resultSet.getString("rubric_version"),
                                resultSet.getTimestamp("created_at").toLocalDateTime()
                        );
                    } catch (JsonProcessingException exception) {
                        throw new IllegalStateException("评分反馈反序列化失败", exception);
                    }
                },
                sessionId
        ).stream().findFirst();
    }

    private void putScore(Map<String, BigDecimal> scores, String dimension, BigDecimal value) {
        if (value != null) {
            scores.put(dimension, value);
        }
    }
}
