package com.xihack.vocational.infrastructure.persistence;

import com.xihack.vocational.domain.model.McnDistributionLink;
import com.xihack.vocational.domain.repository.McnDistributionRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.Optional;

/**
 * MCN 分发链接 MySQL 仓储适配器。
 */
@Repository
public class McnDistributionRepositoryAdapter implements McnDistributionRepository {

    private final JdbcTemplate jdbcTemplate;

    public McnDistributionRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public McnDistributionLink save(McnDistributionLink link) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO mcn_distribution_links "
                            + "(asset_id, creator_name, channel, distribution_code, commission_rate) "
                            + "VALUES (?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, link.assetId());
            statement.setString(2, link.creatorName());
            statement.setString(3, link.channel());
            statement.setString(4, link.distributionCode());
            statement.setBigDecimal(5, link.commissionRate());
            return statement;
        }, keyHolder);
        Long id = keyHolder.getKey().longValue();
        return findById(id).orElseThrow(() -> new IllegalStateException("分发链接保存后读取失败"));
    }

    @Override
    public Optional<McnDistributionLink> findById(Long distributionId) {
        return jdbcTemplate.query(
                "SELECT id, asset_id, creator_name, channel, distribution_code, commission_rate, "
                        + "clicks, orders, created_at FROM mcn_distribution_links WHERE id = ?",
                (resultSet, rowNum) -> {
                    Timestamp createdAt = resultSet.getTimestamp("created_at");
                    return new McnDistributionLink(
                            resultSet.getLong("id"),
                            resultSet.getLong("asset_id"),
                            resultSet.getString("creator_name"),
                            resultSet.getString("channel"),
                            resultSet.getString("distribution_code"),
                            resultSet.getBigDecimal("commission_rate"),
                            resultSet.getInt("clicks"),
                            resultSet.getInt("orders"),
                            createdAt == null ? null : createdAt.toLocalDateTime()
                    );
                },
                distributionId
        ).stream().findFirst();
    }
}
