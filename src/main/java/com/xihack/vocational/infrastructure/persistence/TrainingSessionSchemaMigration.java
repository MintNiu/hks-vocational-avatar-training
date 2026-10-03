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

        // 幼儿课堂不参与能力评分。历史表最初将评分列设为 NOT NULL，迁移为可空后才能持久化“仅记录、不评分”。
        Integer reportTableCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables "
                        + "WHERE table_schema = DATABASE() "
                        + "AND table_name = 'evaluation_reports'",
                Integer.class
        );
        Integer requiredScoreColumnCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() "
                        + "AND table_name = 'evaluation_reports' "
                        + "AND column_name IN ('requirement_understanding', 'communication', "
                        + "'service_attitude', 'conversion_ability', 'total_score') "
                        + "AND is_nullable = 'NO'",
                Integer.class
        );
        if (reportTableCount != null && reportTableCount > 0
                && requiredScoreColumnCount != null && requiredScoreColumnCount > 0) {
            jdbcTemplate.execute("ALTER TABLE evaluation_reports "
                    + "MODIFY COLUMN requirement_understanding DECIMAL(5,2) NULL, "
                    + "MODIFY COLUMN communication DECIMAL(5,2) NULL, "
                    + "MODIFY COLUMN service_attitude DECIMAL(5,2) NULL, "
                    + "MODIFY COLUMN conversion_ability DECIMAL(5,2) NULL, "
                    + "MODIFY COLUMN total_score DECIMAL(5,2) NULL");
            // 将旧版幼儿报告的评分清空，避免教师工作台或家长报告继续展示历史分数。
        }
        // 清理旧版幼儿报告中的分数；条件保证迁移完成后重复启动不会反复更新整张表。
        if (reportTableCount != null && reportTableCount > 0) {
            jdbcTemplate.update("UPDATE evaluation_reports er "
                    + "JOIN training_sessions ts ON ts.id = er.session_id "
                    + "SET er.requirement_understanding = NULL, "
                    + "er.communication = NULL, "
                    + "er.service_attitude = NULL, "
                    + "er.conversion_ability = NULL, "
                    + "er.total_score = NULL "
                    + "WHERE (ts.child_id IS NOT NULL OR ts.scenario_id = 5) "
                    + "AND er.total_score IS NOT NULL");
        }
    }
}
