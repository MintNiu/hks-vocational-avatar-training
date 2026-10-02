package com.xihack.vocational.infrastructure.persistence;

import com.xihack.vocational.domain.model.EcosystemSettlement;
import com.xihack.vocational.domain.repository.EcosystemSettlementRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;

/**
 * 平台权益结算 MySQL 仓储适配器。
 */
@Repository
public class EcosystemSettlementRepositoryAdapter implements EcosystemSettlementRepository {

    private final JdbcTemplate jdbcTemplate;

    public EcosystemSettlementRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public EcosystemSettlement save(EcosystemSettlement settlement) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO ecosystem_settlements "
                            + "(distribution_id, gross_amount, creator_amount, platform_points, status) "
                            + "VALUES (?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, settlement.distributionId());
            statement.setBigDecimal(2, settlement.grossAmount());
            statement.setBigDecimal(3, settlement.creatorAmount());
            statement.setBigDecimal(4, settlement.platformPoints());
            statement.setString(5, settlement.status());
            return statement;
        }, keyHolder);
        Long id = keyHolder.getKey().longValue();
        Timestamp now = Timestamp.valueOf(settlement.createdAt());
        return new EcosystemSettlement(
                id,
                settlement.distributionId(),
                settlement.grossAmount(),
                settlement.creatorAmount(),
                settlement.platformPoints(),
                settlement.status(),
                now.toLocalDateTime()
        );
    }
}
