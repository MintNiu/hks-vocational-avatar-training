package com.xihack.vocational.infrastructure.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AI 服务连接配置。
 *
 * @param provider 服务提供方
 * @param baseUrl OpenAI 兼容接口地址
 * @param apiKey 服务密钥
 * @param model 默认模型名称
 * @param ttsEnabled 是否启用 MiniMax 语音合成
 * @param ttsModel 语音合成模型
 * @param ttsVoiceId 默认音色编号
 * @param ttsSpeed 语速，MiniMax 接口使用整数参数
 * @param ttsVolume 音量，MiniMax 接口使用整数参数
 * @param ttsPitch 音调
 */
@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(
        String provider,
        String baseUrl,
        String apiKey,
        String model,
        boolean ttsEnabled,
        String ttsModel,
        String ttsVoiceId,
        int ttsSpeed,
        int ttsVolume,
        int ttsPitch
) {
}
