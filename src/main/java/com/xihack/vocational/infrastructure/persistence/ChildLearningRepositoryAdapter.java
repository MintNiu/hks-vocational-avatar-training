package com.xihack.vocational.infrastructure.persistence;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xihack.vocational.domain.model.ChildChatRecord;
import com.xihack.vocational.domain.model.ChildTrainingReport;
import com.xihack.vocational.domain.model.InputType;
import com.xihack.vocational.domain.model.Speaker;
import com.xihack.vocational.domain.repository.ChildLearningRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

/**
 * 幼儿聊天与报告查询适配器。只读查询按幼儿和可选 guardianId 过滤。
 */
@Repository
public class ChildLearningRepositoryAdapter implements ChildLearningRepository {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public ChildLearningRepositoryAdapter(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<ChildChatRecord> findChatRecords(Long childId) {
        return jdbcTemplate.query(
                "SELECT ts.child_id, ts.id AS session_id, cm.id AS message_id, "
                        + "sc.name AS scenario_name, cm.speaker, cm.input_type, cm.content, cm.created_at "
                        + "FROM conversation_messages cm "
                        + "JOIN training_sessions ts ON ts.id = cm.session_id "
                        + "JOIN training_scenarios sc ON sc.id = ts.scenario_id "
                        + "WHERE ts.child_id = ? ORDER BY cm.created_at, cm.id",
                (resultSet, rowNum) -> new ChildChatRecord(
                        resultSet.getLong("child_id"),
                        resultSet.getLong("session_id"),
                        resultSet.getLong("message_id"),
                        resultSet.getString("scenario_name"),
                        Speaker.valueOf(resultSet.getString("speaker")),
                        InputType.valueOf(resultSet.getString("input_type")),
                        resultSet.getString("content"),
                        resultSet.getTimestamp("created_at").toLocalDateTime()
                ),
                childId
        );
    }

    @Override
    public List<ChildTrainingReport> findReports(Long childId, Long guardianId) {
        StringBuilder sql = new StringBuilder(
                // 幼儿报告只提供聊天与异常反馈，明确不向家长查询能力评分。
                "SELECT ts.child_id, er.session_id, sc.name AS scenario_name, NULL AS total_score, "
                        + "er.feedback_json, er.model_name, er.rubric_version, er.created_at "
                        + "FROM evaluation_reports er "
                        + "JOIN training_sessions ts ON ts.id = er.session_id "
                        + "JOIN children c ON c.id = ts.child_id "
                        + "JOIN training_scenarios sc ON sc.id = ts.scenario_id "
                        + "WHERE ts.child_id = ?"
        );
        if (guardianId != null) {
            sql.append(" AND c.guardian_id = ?");
        }
        sql.append(" ORDER BY er.created_at DESC, er.id DESC");
        Object[] parameters = guardianId == null
                ? new Object[]{childId}
                : new Object[]{childId, guardianId};
        return jdbcTemplate.query(
                sql.toString(),
                (resultSet, rowNum) -> new ChildTrainingReport(
                        resultSet.getLong("child_id"),
                        resultSet.getLong("session_id"),
                        resultSet.getString("scenario_name"),
                        resultSet.getBigDecimal("total_score"),
                        readFeedback(resultSet.getString("feedback_json")),
                        resultSet.getString("model_name"),
                        resultSet.getString("rubric_version"),
                        resultSet.getTimestamp("created_at").toLocalDateTime()
                ),
                parameters
        );
    }

    private List<String> readFeedback(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (IOException exception) {
            throw new IllegalStateException("幼儿报告反馈反序列化失败", exception);
        }
    }
}
