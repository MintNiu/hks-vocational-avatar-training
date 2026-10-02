package com.xihack.vocational.interfaces.rest.tts;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * TTS 接口请求和响应 DTO。
 */
public final class TtsRestDto {

    private TtsRestDto() {
    }

    public record SynthesizeRequest(
            @NotBlank @Size(max = 10_000) String text,
            String locale,
            String voiceId
    ) {
    }

    public record VoiceResponse(
            String voiceId,
            String name,
            String locale,
            String description
    ) {
    }

    public record VoiceListResponse(List<VoiceResponse> items) {
    }
}
