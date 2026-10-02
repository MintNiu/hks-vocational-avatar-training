package com.xihack.vocational.infrastructure.ai;

import com.xihack.vocational.application.port.out.TtsGateway;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 非 real-ai 配置下的 TTS 占位适配器。
 *
 * <p>本地 Mock 模式保留音色目录，但合成接口明确提示未启用真实供应商，前端可回退到浏览器语音。</p>
 */
@Component
@Profile("!real-ai")
public class MockTtsGateway implements TtsGateway {

    private static final List<TtsVoice> SYSTEM_VOICES = List.of(
            new TtsVoice("Chinese (Mandarin)_Warm_Girl", "温柔女声", "zh-CN", "MiniMax 系统音色（需启用 real-ai）"),
            new TtsVoice("Chinese (Mandarin)_Mature_Woman", "成熟女声", "zh-CN", "MiniMax 系统音色（需启用 real-ai）"),
            new TtsVoice("Chinese (Mandarin)_Sweet_Lady", "甜美女声", "zh-CN", "MiniMax 系统音色（需启用 real-ai）"),
            new TtsVoice("Chinese (Mandarin)_Gentle_Youth", "温和青年", "zh-CN", "MiniMax 系统音色（需启用 real-ai）"),
            new TtsVoice("Chinese (Mandarin)_Male_Announcer", "男声播报", "zh-CN", "MiniMax 系统音色（需启用 real-ai）")
    );

    @Override
    public TtsAudio synthesize(TtsRequest request) {
        throw new IllegalStateException("当前未启用 real-ai，MiniMax TTS 不可用");
    }

    @Override
    public List<TtsVoice> voices() {
        return SYSTEM_VOICES;
    }
}
