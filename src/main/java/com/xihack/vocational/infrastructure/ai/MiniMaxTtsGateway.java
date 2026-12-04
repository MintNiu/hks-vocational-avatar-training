package com.xihack.vocational.infrastructure.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xihack.vocational.application.port.out.TtsGateway;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;
import java.util.HexFormat;

/**
 * MiniMax TTS HTTP 适配器。
 *
 * <p>MiniMax 同步 TTS 接口返回十六进制编码音频，本适配器在基础设施层解码为 MP3 字节，
 * 应用层和接口层无需感知供应商协议。</p>
 */
@Component
@Profile("real-ai")
public class MiniMaxTtsGateway implements TtsGateway {

    private static final List<TtsVoice> SYSTEM_VOICES = List.of(
            new TtsVoice("Chinese (Mandarin)_Warm_Girl", "温柔女声", "zh-CN", "自然、亲和，适合职业教练播报"),
            new TtsVoice("Chinese (Mandarin)_Mature_Woman", "成熟女声", "zh-CN", "稳重、清晰，适合课程讲解"),
            new TtsVoice("Chinese (Mandarin)_Sweet_Lady", "甜美女声", "zh-CN", "轻快、亲切，适合互动练习"),
            new TtsVoice("Chinese (Mandarin)_Gentle_Youth", "温和青年", "zh-CN", "中性、自然，适合职业场景"),
            new TtsVoice("Chinese (Mandarin)_Male_Announcer", "男声播报", "zh-CN", "清晰、正式，适合课程播报")
    );

    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public MiniMaxTtsGateway(
            AiProperties properties,
            ObjectMapper objectMapper,
            RestClient.Builder restClientBuilder
    ) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new IllegalArgumentException("real-ai profile 需要配置 HKS_MINIMAX_API_KEY");
        }
        if (properties.baseUrl() == null || properties.baseUrl().isBlank()) {
            throw new IllegalArgumentException("real-ai profile 需要在本机环境变量 HKS_MINIMAX_BASE_URL 中配置模型地址");
        }
        if (!properties.ttsEnabled()) {
            throw new IllegalArgumentException("MiniMax TTS 已被配置关闭");
        }
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClientBuilder
                .baseUrl(properties.baseUrl())
                .defaultHeader("Authorization", "Bearer " + properties.apiKey())
                .build();
    }

    @Override
    public TtsAudio synthesize(TtsRequest request) {
        String voiceId = request.voiceId() == null || request.voiceId().isBlank()
                ? properties.ttsVoiceId()
                : request.voiceId();
        Map<String, Object> payload = Map.of(
                "model", properties.ttsModel(),
                "text", request.text(),
                "stream", false,
                "language_boost", "auto",
                "output_format", "hex",
                "voice_setting", Map.of(
                        "voice_id", voiceId,
                        "speed", properties.ttsSpeed(),
                        "vol", properties.ttsVolume(),
                        "pitch", properties.ttsPitch()
                ),
                "audio_setting", Map.of(
                        "sample_rate", 32000,
                        "bitrate", 128000,
                        "format", "mp3",
                        "channel", 1
                )
        );
        String response;
        try {
            response = restClient.post()
                    .uri("/t2a_v2")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException exception) {
            throw new IllegalStateException("MiniMax TTS HTTP 请求失败，状态码：" + exception.getStatusCode().value());
        }
        try {
            JsonNode root = objectMapper.readTree(response);
            JsonNode baseResponse = root.path("base_resp");
            int statusCode = baseResponse.path("status_code").asInt(-1);
            if (statusCode != 0) {
                throw new IllegalStateException("MiniMax TTS 请求失败：" + baseResponse.path("status_msg").asText("未知错误"));
            }
            String audioHex = root.path("data").path("audio").asText("");
            if (audioHex.isBlank()) {
                throw new IllegalStateException("MiniMax TTS 未返回音频内容");
            }
            byte[] audio = HexFormat.of().parseHex(audioHex);
            if (audio.length == 0) {
                throw new IllegalStateException("MiniMax TTS 返回空音频");
            }
            return new TtsAudio(audio, audioMediaType(), properties.ttsModel(), voiceId);
        } catch (IllegalStateException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException("MiniMax TTS 响应解析失败", exception);
        }
    }

    @Override
    public List<TtsVoice> voices() {
        return SYSTEM_VOICES;
    }

    private String audioMediaType() {
        return "audio/mpeg";
    }
}
