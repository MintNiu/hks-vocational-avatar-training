package com.xihack.vocational.application.command;

/**
 * 创建 P6 数字人内容资产命令。
 */
public record CreateContentAssetCommand(
        Long scenarioId,
        String name,
        String locale,
        String channel,
        String deliveryMode
) {
}
