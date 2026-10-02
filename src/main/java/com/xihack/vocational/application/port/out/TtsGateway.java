package com.xihack.vocational.application.port.out;

import java.util.List;

/**
 * 语音合成能力端口。
 *
 * <p>应用层只依赖该接口，具体的 MiniMax 协议和音频编码由基础设施层负责。</p>
 */
public interface TtsGateway {

    /**
     * 将数字人文本转换为音频。
     *
     * @param request 合成请求
     * @return MP3 音频及其元数据
     */
    TtsAudio synthesize(TtsRequest request);

    /**
     * 返回当前供应商允许使用的系统音色。
     *
     * @return 音色选项
     */
    List<TtsVoice> voices();

    record TtsRequest(String text, String locale, String voiceId) {
    }

    record TtsAudio(byte[] content, String contentType, String modelName, String voiceId) {
    }

    record TtsVoice(String voiceId, String name, String locale, String description) {
    }
}
