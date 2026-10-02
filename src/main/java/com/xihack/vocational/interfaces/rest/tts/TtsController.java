package com.xihack.vocational.interfaces.rest.tts;

import com.xihack.vocational.application.port.out.TtsGateway;
import com.xihack.vocational.application.service.TtsApplicationService;
import com.xihack.vocational.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 数字人 TTS REST 适配器。
 */
@RestController
@RequestMapping("/api/v1/tts")
public class TtsController {

    private final TtsApplicationService ttsApplicationService;

    public TtsController(TtsApplicationService ttsApplicationService) {
        this.ttsApplicationService = ttsApplicationService;
    }

    /**
     * 查询前端可选择的 MiniMax 系统音色。
     *
     * @return 音色目录
     */
    @GetMapping("/voices")
    public ApiResponse<TtsRestDto.VoiceListResponse> voices() {
        List<TtsRestDto.VoiceResponse> items = ttsApplicationService.voices().stream()
                .map(this::toVoiceResponse)
                .toList();
        return ApiResponse.ok(new TtsRestDto.VoiceListResponse(items));
    }

    /**
     * 生成 MP3 音频，使用二进制响应避免把大段音频再次编码为 JSON。
     *
     * @param request 合成请求
     * @return MP3 音频
     */
    @PostMapping(value = "/synthesize", consumes = MediaType.APPLICATION_JSON_VALUE, produces = "audio/mpeg")
    public ResponseEntity<byte[]> synthesize(@Valid @RequestBody TtsRestDto.SynthesizeRequest request) {
        TtsGateway.TtsAudio audio = ttsApplicationService.synthesize(
                request.text(),
                request.locale(),
                request.voiceId()
        );
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(audio.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-TTS-Model", audio.modelName())
                .header("X-TTS-Voice", audio.voiceId())
                .body(audio.content());
    }

    private TtsRestDto.VoiceResponse toVoiceResponse(TtsGateway.TtsVoice voice) {
        return new TtsRestDto.VoiceResponse(
                voice.voiceId(),
                voice.name(),
                voice.locale(),
                voice.description()
        );
    }
}
