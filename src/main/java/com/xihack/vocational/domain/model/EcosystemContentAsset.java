package com.xihack.vocational.domain.model;

import java.time.LocalDateTime;

/**
 * P6 内容资产聚合根。
 *
 * <p>内容资产由数字人脚本组成，后续可进入版权确权、MCN 分发和权益结算流程。</p>
 */
public final class EcosystemContentAsset {

    private final Long id;
    private final Long scenarioId;
    private final String name;
    private final String locale;
    private final String channel;
    private final String deliveryMode;
    private final String scriptText;
    private final String contentHash;
    private String copyrightStatus;
    private String copyrightTxId;
    private final LocalDateTime createdAt;

    public EcosystemContentAsset(
            Long id,
            Long scenarioId,
            String name,
            String locale,
            String channel,
            String deliveryMode,
            String scriptText,
            String contentHash,
            String copyrightStatus,
            String copyrightTxId,
            LocalDateTime createdAt
    ) {
        this.id = id;
        this.scenarioId = scenarioId;
        this.name = name;
        this.locale = locale;
        this.channel = channel;
        this.deliveryMode = deliveryMode;
        this.scriptText = scriptText;
        this.contentHash = contentHash;
        this.copyrightStatus = copyrightStatus;
        this.copyrightTxId = copyrightTxId;
        this.createdAt = createdAt;
    }

    /**
     * 将资产标记为已提交确权。
     *
     * @param transactionId 链上或模拟链交易编号
     */
    public void registerCopyright(String transactionId) {
        this.copyrightStatus = "REGISTERED";
        this.copyrightTxId = transactionId;
    }

    public Long id() {
        return id;
    }

    public Long scenarioId() {
        return scenarioId;
    }

    public String name() {
        return name;
    }

    public String locale() {
        return locale;
    }

    public String channel() {
        return channel;
    }

    public String deliveryMode() {
        return deliveryMode;
    }

    public String scriptText() {
        return scriptText;
    }

    public String contentHash() {
        return contentHash;
    }

    public String copyrightStatus() {
        return copyrightStatus;
    }

    public String copyrightTxId() {
        return copyrightTxId;
    }

    public LocalDateTime createdAt() {
        return createdAt;
    }
}
