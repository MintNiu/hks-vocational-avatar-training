package com.xihack.vocational.infrastructure.persistence;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 训练会话表的轻量兼容迁移。
 *
 * <p>早期演示库没有 child_id 列，而部分 MySQL 版本不支持
 * {@code ALTER TABLE ... ADD COLUMN IF NOT EXISTS}。这里先查询元数据再执行迁移，
 * 避免在 schema.sql 中使用版本相关语法，也避免用 continue-on-error 掩盖其他建表错误。</p>
 */
@Component
public class TrainingSessionSchemaMigration implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public TrainingSessionSchemaMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer columnCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() "
                        + "AND table_name = 'training_sessions' "
                        + "AND column_name = 'child_id'",
                Integer.class
        );
        if (columnCount != null && columnCount == 0) {
            jdbcTemplate.execute("ALTER TABLE training_sessions ADD COLUMN child_id BIGINT NULL");
        }
    }
}
