package com.xihack.vocational.infrastructure.persistence;

import com.xihack.vocational.domain.model.TrainingClass;
import com.xihack.vocational.domain.repository.TrainingClassRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

/**
 * 班级 JDBC 适配器，保持基础设施细节不泄漏到应用层。
 */
@Repository
public class TrainingClassRepositoryAdapter implements TrainingClassRepository {

    private final JdbcTemplate jdbcTemplate;

    public TrainingClassRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public TrainingClass save(TrainingClass trainingClass) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO training_classes(name, teacher_name, description) VALUES (?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setString(1, trainingClass.name());
            statement.setString(2, trainingClass.teacherName());
            statement.setString(3, trainingClass.description());
            return statement;
        }, keyHolder);
        return new TrainingClass(
                keyHolder.getKey().longValue(),
                trainingClass.name(),
                trainingClass.teacherName(),
                trainingClass.description(),
                trainingClass.createdAt()
        );
    }

    @Override
    public List<TrainingClass> findAll() {
        return jdbcTemplate.query(
                "SELECT id, name, teacher_name, description, created_at "
                        + "FROM training_classes ORDER BY created_at DESC, id DESC",
                (resultSet, rowNum) -> new TrainingClass(
                        resultSet.getLong("id"),
                        resultSet.getString("name"),
                        resultSet.getString("teacher_name"),
                        resultSet.getString("description"),
                        resultSet.getTimestamp("created_at").toLocalDateTime()
                )
        );
    }

    @Override
    public Optional<TrainingClass> findById(Long classId) {
        return jdbcTemplate.query(
                "SELECT id, name, teacher_name, description, created_at "
                        + "FROM training_classes WHERE id = ?",
                (resultSet, rowNum) -> new TrainingClass(
                        resultSet.getLong("id"),
                        resultSet.getString("name"),
                        resultSet.getString("teacher_name"),
                        resultSet.getString("description"),
                        resultSet.getTimestamp("created_at").toLocalDateTime()
                ),
                classId
        ).stream().findFirst();
    }
}
