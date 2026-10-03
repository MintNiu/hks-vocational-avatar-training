package com.xihack.vocational.infrastructure.persistence;

import com.xihack.vocational.domain.model.ConversationMessage;
import com.xihack.vocational.domain.model.InputType;
import com.xihack.vocational.domain.model.SessionStatus;
import com.xihack.vocational.domain.model.Speaker;
import com.xihack.vocational.domain.model.TrainingSession;
import com.xihack.vocational.domain.model.TrainingSessionSummary;
import com.xihack.vocational.domain.repository.TrainingSessionRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public class TrainingSessionRepositoryAdapter implements TrainingSessionRepository {

    private final JdbcTemplate jdbcTemplate;

    public TrainingSessionRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public TrainingSession save(TrainingSession session) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO training_sessions(user_id, scenario_id, child_id, status, started_at) " +
                            "VALUES (?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, session.getUserId());
            statement.setLong(2, session.getScenarioId());
            statement.setObject(3, session.getChildId());
            statement.setString(4, session.getStatus().name());
            statement.setObject(5, session.getStartedAt());
            return statement;
        }, keyHolder);
        return TrainingSession.restore(
                keyHolder.getKey().longValue(),
                session.getUserId(),
                session.getScenarioId(),
                session.getChildId(),
                session.getStatus(),
                session.getStartedAt(),
                session.getCompletedAt()
        );
    }

    @Override
    public Optional<TrainingSession> findById(Long sessionId) {
        return jdbcTemplate.query(
                "SELECT id, user_id, scenario_id, child_id, status, started_at, completed_at " +
                        "FROM training_sessions WHERE id = ?",
                (resultSet, rowNum) -> TrainingSession.restore(
                        resultSet.getLong("id"),
                        resultSet.getLong("user_id"),
                        resultSet.getLong("scenario_id"),
                        resultSet.getObject("child_id", Long.class),
                        SessionStatus.valueOf(resultSet.getString("status")),
                        resultSet.getTimestamp("started_at").toLocalDateTime(),
                        resultSet.getTimestamp("completed_at") == null
                                ? null
                                : resultSet.getTimestamp("completed_at").toLocalDateTime()
                ),
                sessionId
        ).stream().findFirst();
    }

    @Override
    public List<TrainingSessionSummary> findByUserId(Long userId) {
        return jdbcTemplate.query(
                "SELECT ts.id, s.name AS scenario_name, s.job_role, ts.status, "
                        + "ts.started_at, ts.completed_at, CASE WHEN ts.child_id IS NOT NULL OR ts.scenario_id = 5 "
                        + "THEN NULL ELSE latest.total_score END AS total_score, latest.created_at "
                        + "FROM training_sessions ts "
                        + "JOIN training_scenarios s ON s.id = ts.scenario_id "
                        + "LEFT JOIN ("
                        + "SELECT er.session_id, er.total_score, er.created_at "
                        + "FROM evaluation_reports er "
                        + "JOIN (SELECT session_id, MAX(id) AS report_id "
                        + "FROM evaluation_reports GROUP BY session_id) latest_id "
                        + "ON latest_id.report_id = er.id"
                        + ") latest ON latest.session_id = ts.id "
                        + "WHERE ts.user_id = ? ORDER BY ts.started_at DESC",
                (resultSet, rowNum) -> new TrainingSessionSummary(
                        resultSet.getLong("id"),
                        resultSet.getString("scenario_name"),
                        resultSet.getString("job_role"),
                        SessionStatus.valueOf(resultSet.getString("status")),
                        resultSet.getTimestamp("started_at").toLocalDateTime(),
                        resultSet.getTimestamp("completed_at") == null
                                ? null
                                : resultSet.getTimestamp("completed_at").toLocalDateTime(),
                        resultSet.getBigDecimal("total_score"),
                        resultSet.getTimestamp("created_at") == null
                                ? null
                                : resultSet.getTimestamp("created_at").toLocalDateTime()
                ),
                userId
        );
    }

    @Override
    public void saveMessage(ConversationMessage message) {
        jdbcTemplate.update(
                "INSERT INTO conversation_messages(session_id, speaker, input_type, content, created_at) " +
                        "VALUES (?, ?, ?, ?, ?)",
                message.sessionId(),
                message.speaker().name(),
                message.inputType().name(),
                message.content(),
                message.createdAt()
        );
    }

    @Override
    public List<ConversationMessage> findMessages(Long sessionId) {
        return jdbcTemplate.query(
                "SELECT id, session_id, speaker, input_type, content, created_at " +
                        "FROM conversation_messages WHERE session_id = ? ORDER BY id",
                (resultSet, rowNum) -> new ConversationMessage(
                        resultSet.getLong("id"),
                        resultSet.getLong("session_id"),
                        Speaker.valueOf(resultSet.getString("speaker")),
                        InputType.valueOf(resultSet.getString("input_type")),
                        resultSet.getString("content"),
                        resultSet.getTimestamp("created_at").toLocalDateTime()
                ),
                sessionId
        );
    }

    @Override
    public void update(TrainingSession session) {
        jdbcTemplate.update(
                "UPDATE training_sessions SET status = ?, completed_at = ? WHERE id = ?",
                session.getStatus().name(),
                session.getCompletedAt(),
                session.getId()
        );
    }
}
