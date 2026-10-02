package com.xihack.vocational.domain.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 学员作答期间的面部状态监测事件。
 *
 * <p>事件只参与本次评分和反馈记录，不单独建立持久化表。</p>
 *
 * @param eventType 事件类型，例如 NEGATIVE_EMOTION、LOOK_AWAY
 * @param label 面部状态标签，例如 皱眉、视线偏移
 * @param penalty 事件建议扣分
 * @param occurredAt 事件发生时间
 */
public record FacialMonitoringEvent(
        String eventType,
        String label,
        BigDecimal penalty,
        LocalDateTime occurredAt
) {
}
