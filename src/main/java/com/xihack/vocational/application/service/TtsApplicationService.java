package com.xihack.vocational.application.service;

import com.xihack.vocational.application.port.out.TtsGateway;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 语音合成应用服务，负责校验输入并编排供应商端口。
 */
@Service
public class TtsApplicationService {

    private static final int MAX_TEXT_LENGTH = 10_000;

    private final TtsGateway ttsGateway;

    public TtsApplicationService(TtsGateway ttsGateway) {
        this.ttsGateway = ttsGateway;
    }

    /**
     * 生成数字人播报音频。
     *
     * @param text 待播报文本
     * @param locale 文本语言
     * @param voiceId 请求音色，为空时使用供应商默认音色
     * @return 音频结果
     */
    public TtsGateway.TtsAudio synthesize(String text, String locale, String voiceId) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("语音文本不能为空");
        }
        String normalizedText = text.trim();
        if (normalizedText.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("语音文本不能超过 10000 个字符");
        }
        String normalizedLocale = locale == null || locale.isBlank() ? "zh-CN" : locale.trim();
        String normalizedVoiceId = voiceId == null ? "" : voiceId.trim();
        if (!normalizedVoiceId.isBlank()
                && ttsGateway.voices().stream().noneMatch(voice -> voice.voiceId().equals(normalizedVoiceId))) {
            throw new IllegalArgumentException("只允许使用当前音色目录中的 MiniMax 系统音色");
        }
        return ttsGateway.synthesize(new TtsGateway.TtsRequest(
                normalizedText,
                normalizedLocale,
                normalizedVoiceId
        ));
    }

    /**
     * 查询当前供应商可用的系统音色。
     *
     * @return 音色列表
     */
    public List<TtsGateway.TtsVoice> voices() {
        return ttsGateway.voices();
    }
}
