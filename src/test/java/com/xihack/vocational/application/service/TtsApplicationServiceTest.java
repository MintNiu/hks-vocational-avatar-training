package com.xihack.vocational.application.service;

import com.xihack.vocational.application.port.out.TtsGateway;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * TTS 应用服务测试，验证输入边界和端口调用契约。
 */
class TtsApplicationServiceTest {

    private final TtsGateway ttsGateway = mock(TtsGateway.class);
    private final TtsApplicationService service = new TtsApplicationService(ttsGateway);

    @Test
    void synthesizeShouldTrimTextAndUseRequestedVoice() {
        TtsGateway.TtsAudio expected = new TtsGateway.TtsAudio(
                new byte[]{1, 2, 3}, "audio/mpeg", "speech-2.8-hd", "voice-a"
        );
        org.mockito.Mockito.when(ttsGateway.voices()).thenReturn(List.of(
                new TtsGateway.TtsVoice("voice-a", "温柔女声", "zh-CN", "自然")
        ));
        org.mockito.Mockito.when(ttsGateway.synthesize(any())).thenReturn(expected);

        TtsGateway.TtsAudio actual = service.synthesize("  你好  ", "zh-CN", " voice-a ");

        assertThat(actual).isSameAs(expected);
        verify(ttsGateway).synthesize(new TtsGateway.TtsRequest("你好", "zh-CN", "voice-a"));
    }

    @Test
    void synthesizeShouldRejectTextLongerThanProviderLimit() {
        String text = "a".repeat(10_001);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> service.synthesize(text, "zh-CN", "voice-a"))
                .withMessage("语音文本不能超过 10000 个字符");
    }

    @Test
    void synthesizeShouldRejectVoiceOutsideSystemVoiceCatalog() {
        org.mockito.Mockito.when(ttsGateway.voices()).thenReturn(List.of(
                new TtsGateway.TtsVoice("voice-a", "温柔女声", "zh-CN", "自然")
        ));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> service.synthesize("你好", "zh-CN", "cloned-voice"))
                .withMessage("只允许使用当前音色目录中的 MiniMax 系统音色");
    }

    @Test
    void voicesShouldDelegateToProvider() {
        List<TtsGateway.TtsVoice> voices = List.of(
                new TtsGateway.TtsVoice("voice-a", "温柔女声", "zh-CN", "自然")
        );
        org.mockito.Mockito.when(ttsGateway.voices()).thenReturn(voices);

        assertThat(service.voices()).containsExactlyElementsOf(voices);
    }
}
