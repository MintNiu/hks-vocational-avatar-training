package com.xihack.vocational.infrastructure.persistence;

import com.xihack.vocational.domain.model.EcosystemContentAsset;
import com.xihack.vocational.domain.model.EcosystemOverview;
import com.xihack.vocational.domain.repository.EcosystemContentAssetRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

/**
 * 内容资产 MySQL 仓储适配器。
 */
@Repository
public class EcosystemContentAssetRepositoryAdapter implements EcosystemContentAssetRepository {

    private final JdbcTemplate jdbcTemplate;

    public EcosystemContentAssetRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public EcosystemContentAsset save(EcosystemContentAsset asset) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO ecosystem_content_assets "
                            + "(scenario_id, name, locale, channel, delivery_mode, script_text, content_hash, "
                            + "copyright_status, copyright_tx_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, asset.scenarioId());
            statement.setString(2, asset.name());
            statement.setString(3, asset.locale());
            statement.setString(4, asset.channel());
            statement.setString(5, asset.deliveryMode());
            statement.setString(6, asset.scriptText());
            statement.setString(7, asset.contentHash());
            statement.setString(8, asset.copyrightStatus());
            statement.setString(9, asset.copyrightTxId());
            return statement;
        }, keyHolder);
        Long id = keyHolder.getKey().longValue();
        return findById(id).orElseThrow(() -> new IllegalStateException("内容资产保存后读取失败"));
    }

    @Override
    public Optional<EcosystemContentAsset> findById(Long assetId) {
        return jdbcTemplate.query(
                "SELECT id, scenario_id, name, locale, channel, delivery_mode, script_text, content_hash, "
                        + "copyright_status, copyright_tx_id, created_at "
                        + "FROM ecosystem_content_assets WHERE id = ?",
                (resultSet, rowNum) -> mapAsset(resultSet),
                assetId
        ).stream().findFirst();
    }

    @Override
    public EcosystemContentAsset updateCopyright(EcosystemContentAsset asset) {
        jdbcTemplate.update(
                "UPDATE ecosystem_content_assets SET copyright_status = ?, copyright_tx_id = ? WHERE id = ?",
                asset.copyrightStatus(),
                asset.copyrightTxId(),
                asset.id()
        );
        return findById(asset.id()).orElseThrow(() -> new IllegalStateException("内容资产确权后读取失败"));
    }

    @Override
    public EcosystemOverview overview() {
        Long assetCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ecosystem_content_assets", Long.class
        );
        Long registeredCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ecosystem_content_assets WHERE copyright_status = 'REGISTERED'",
                Long.class
        );
        Long linkCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mcn_distribution_links", Long.class
        );
        BigDecimal settledAmount = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(creator_amount), 0) FROM ecosystem_settlements",
                BigDecimal.class
        );
        List<EcosystemContentAsset> recentAssets = jdbcTemplate.query(
                "SELECT id, scenario_id, name, locale, channel, delivery_mode, script_text, content_hash, "
                        + "copyright_status, copyright_tx_id, created_at "
                        + "FROM ecosystem_content_assets ORDER BY created_at DESC, id DESC LIMIT 8",
                (resultSet, rowNum) -> mapAsset(resultSet)
        );
        return new EcosystemOverview(
                assetCount == null ? 0 : assetCount,
                registeredCount == null ? 0 : registeredCount,
                linkCount == null ? 0 : linkCount,
                settledAmount == null ? BigDecimal.ZERO : settledAmount,
                recentAssets
        );
    }

    private EcosystemContentAsset mapAsset(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        Timestamp createdAt = resultSet.getTimestamp("created_at");
        return new EcosystemContentAsset(
                resultSet.getLong("id"),
                resultSet.getLong("scenario_id"),
                resultSet.getString("name"),
                resultSet.getString("locale"),
                resultSet.getString("channel"),
                resultSet.getString("delivery_mode"),
                resultSet.getString("script_text"),
                resultSet.getString("content_hash"),
                resultSet.getString("copyright_status"),
                resultSet.getString("copyright_tx_id"),
                createdAt == null ? null : createdAt.toLocalDateTime()
        );
    }
}
