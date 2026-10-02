package com.xihack.vocational.infrastructure.persistence;

import com.xihack.vocational.domain.model.ChildProfile;
import com.xihack.vocational.domain.repository.ChildProfileRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

/**
 * 幼儿档案 JDBC 适配器。
 */
@Repository
public class ChildProfileRepositoryAdapter implements ChildProfileRepository {

    private final JdbcTemplate jdbcTemplate;

    public ChildProfileRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public ChildProfile save(ChildProfile childProfile) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO children(class_id, name, guardian_id, guardian_name) VALUES (?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, childProfile.classId());
            statement.setString(2, childProfile.name());
            statement.setObject(3, childProfile.guardianId());
            statement.setString(4, childProfile.guardianName());
            return statement;
        }, keyHolder);
        return new ChildProfile(
                keyHolder.getKey().longValue(),
                childProfile.classId(),
                childProfile.name(),
                childProfile.guardianId(),
                childProfile.guardianName(),
                childProfile.createdAt()
        );
    }

    @Override
    public Optional<ChildProfile> findById(Long childId) {
        return jdbcTemplate.query(
                "SELECT id, class_id, name, guardian_id, guardian_name, created_at "
                        + "FROM children WHERE id = ?",
                (resultSet, rowNum) -> map(resultSet),
                childId
        ).stream().findFirst();
    }

    @Override
    public List<ChildProfile> findByClassId(Long classId) {
        return jdbcTemplate.query(
                "SELECT id, class_id, name, guardian_id, guardian_name, created_at "
                        + "FROM children WHERE class_id = ? ORDER BY created_at, id",
                (resultSet, rowNum) -> map(resultSet),
                classId
        );
    }

    private ChildProfile map(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        return new ChildProfile(
                resultSet.getLong("id"),
                resultSet.getLong("class_id"),
                resultSet.getString("name"),
                resultSet.getObject("guardian_id", Long.class),
                resultSet.getString("guardian_name"),
                resultSet.getTimestamp("created_at").toLocalDateTime()
        );
    }
}
