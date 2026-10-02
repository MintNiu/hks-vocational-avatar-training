package com.xihack.vocational.infrastructure.persistence;

import com.xihack.vocational.domain.model.TrainingScenario;
import com.xihack.vocational.domain.model.TrainingScenarioDraft;
import com.xihack.vocational.domain.model.TrainingScenarioSummary;
import com.xihack.vocational.domain.repository.TrainingScenarioRepository;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.sql.PreparedStatement;
import java.sql.Statement;

@Repository
public class TrainingScenarioRepositoryAdapter implements TrainingScenarioRepository {

    private final JdbcTemplate jdbcTemplate;

    public TrainingScenarioRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    /**
     * 查询启用的实训场景，并缓存短期稳定的场景元数据。
     *
     * @param scenarioId 场景编号
     * @return 实训场景
     */
    @Cacheable(cacheNames = "training:scenario", key = "#scenarioId")
    public Optional<TrainingScenario> findEnabledById(Long scenarioId) {
        return jdbcTemplate.query(
                "SELECT id, name, job_role, objective, avatar_name " +
                        "FROM training_scenarios WHERE id = ? AND enabled = 1",
                (resultSet, rowNum) -> new TrainingScenario(
                        resultSet.getLong("id"),
                        resultSet.getString("name"),
                        resultSet.getString("job_role"),
                        resultSet.getString("objective"),
                        resultSet.getString("avatar_name")
                ),
                scenarioId
        ).stream().findFirst();
    }

    @Override
    public List<TrainingScenario> findEnabled() {
        return jdbcTemplate.query(
                "SELECT id, name, job_role, objective, avatar_name "
                        + "FROM training_scenarios WHERE enabled = 1 ORDER BY id",
                (resultSet, rowNum) -> new TrainingScenario(
                        resultSet.getLong("id"),
                        resultSet.getString("name"),
                        resultSet.getString("job_role"),
                        resultSet.getString("objective"),
                        resultSet.getString("avatar_name")
                )
        );
    }

    @Override
    public List<TrainingScenarioSummary> findAll() {
        return jdbcTemplate.query(
                "SELECT id, name, job_role, objective, avatar_name, enabled, created_at "
                        + "FROM training_scenarios ORDER BY id",
                (resultSet, rowNum) -> new TrainingScenarioSummary(
                        resultSet.getLong("id"),
                        resultSet.getString("name"),
                        resultSet.getString("job_role"),
                        resultSet.getString("objective"),
                        resultSet.getString("avatar_name"),
                        resultSet.getBoolean("enabled"),
                        resultSet.getTimestamp("created_at").toLocalDateTime()
                )
        );
    }

    @Override
    @CacheEvict(cacheNames = "training:scenario", allEntries = true)
    public TrainingScenarioSummary create(TrainingScenarioDraft draft) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO training_scenarios "
                            + "(name, job_role, objective, avatar_name, rubric_json, enabled) "
                            + "VALUES (?, ?, ?, ?, JSON_OBJECT('version', 'v1', 'dimensions', "
                            + "JSON_ARRAY('requirement_understanding', 'communication', "
                            + "'service_attitude', 'conversion_ability')), 1)",
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setString(1, draft.name());
            statement.setString(2, draft.jobRole());
            statement.setString(3, draft.objective());
            statement.setString(4, draft.avatarName());
            return statement;
        }, keyHolder);
        Long scenarioId = keyHolder.getKey().longValue();
        return findAll().stream()
                .filter(item -> item.id().equals(scenarioId))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("新增实训场景后读取失败"));
    }

    @Override
    @CacheEvict(cacheNames = "training:scenario", allEntries = true)
    public boolean update(Long scenarioId, TrainingScenarioDraft draft) {
        int affectedRows = jdbcTemplate.update(
                "UPDATE training_scenarios SET name = ?, job_role = ?, objective = ?, avatar_name = ? "
                        + "WHERE id = ?",
                draft.name(),
                draft.jobRole(),
                draft.objective(),
                draft.avatarName(),
                scenarioId
        );
        return affectedRows > 0;
    }

    @Override
    @CacheEvict(cacheNames = "training:scenario", allEntries = true)
    public boolean updateEnabled(Long scenarioId, boolean enabled) {
        int affectedRows = jdbcTemplate.update(
                "UPDATE training_scenarios SET enabled = ? WHERE id = ?",
                enabled,
                scenarioId
        );
        return affectedRows > 0;
    }
}
