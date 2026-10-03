package com.xihack.vocational.infrastructure.persistence;

import com.xihack.vocational.domain.model.TrainingDashboard;
import com.xihack.vocational.domain.repository.TrainingDashboardRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 教师工作台统计查询的 MySQL 适配器。
 */
@Repository
public class TrainingDashboardRepositoryAdapter implements TrainingDashboardRepository {

    private final JdbcTemplate jdbcTemplate;

    public TrainingDashboardRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public TrainingDashboard load() {
        long totalSessions = count("SELECT COUNT(*) FROM training_sessions");
        long completedSessions = count("SELECT COUNT(*) FROM training_sessions WHERE status = 'COMPLETED'");
        BigDecimal averageScore = jdbcTemplate.queryForObject(
                "SELECT COALESCE(AVG(er.total_score), 0) FROM evaluation_reports er "
                        + "JOIN training_sessions ts ON ts.id = er.session_id "
                        + "WHERE ts.child_id IS NULL AND ts.scenario_id <> 5",
                BigDecimal.class
        );
        long activeScenarios = count("SELECT COUNT(*) FROM training_scenarios WHERE enabled = 1");
        List<TrainingDashboard.RecentSession> recentSessions = jdbcTemplate.query(
                "SELECT ts.id, u.name AS learner_name, s.name AS scenario_name, ts.status, "
                        + "ts.started_at, CASE WHEN ts.child_id IS NOT NULL OR ts.scenario_id = 5 "
                        + "THEN NULL ELSE er.total_score END AS total_score "
                        + "FROM training_sessions ts "
                        + "JOIN users u ON u.id = ts.user_id "
                        + "JOIN training_scenarios s ON s.id = ts.scenario_id "
                        + "LEFT JOIN evaluation_reports er ON er.id = ("
                        + "SELECT MAX(er2.id) FROM evaluation_reports er2 "
                        + "WHERE er2.session_id = ts.id) "
                        + "ORDER BY ts.started_at DESC LIMIT 8",
                (resultSet, rowNum) -> new TrainingDashboard.RecentSession(
                        resultSet.getLong("id"),
                        resultSet.getString("learner_name"),
                        resultSet.getString("scenario_name"),
                        resultSet.getString("status"),
                        resultSet.getTimestamp("started_at").toLocalDateTime(),
                        resultSet.getBigDecimal("total_score")
                )
        );
        return new TrainingDashboard(
                totalSessions,
                completedSessions,
                averageScore == null ? BigDecimal.ZERO : averageScore.setScale(2, RoundingMode.HALF_UP),
                activeScenarios,
                recentSessions
        );
    }

    private long count(String sql) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class);
        return value == null ? 0L : value;
    }
}
