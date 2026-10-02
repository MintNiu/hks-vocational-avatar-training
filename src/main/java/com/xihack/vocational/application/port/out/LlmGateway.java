package com.xihack.vocational.application.port.out;

import com.xihack.vocational.domain.model.ConversationMessage;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 大模型能力端口。
 *
 * <p>应用层只依赖该接口，具体模型供应商由基础设施层适配。</p>
 */
public interface LlmGateway {

    /**
     * 根据学员输入生成数字人回复。
     *
     * @param context 场景、历史消息和当前输入
     * @return 数字人回复
     */
    AvatarReply reply(ReplyContext context);

    /**
     * 生成数字人自动讲解和销售脚本。
     *
     * @param context 内容资产上下文
     * @return 可用于课程、短视频或直播的讲解脚本
     */
    PresentationResult generatePresentation(PresentationContext context);

    /**
     * 根据完整对话生成实训评分。
     *
     * @param messages 实训消息
     * @return 评分结果
     */
    EvaluationResult evaluate(List<ConversationMessage> messages);

    record ReplyContext(
            String scenarioName,
            String objective,
            List<ConversationMessage> history,
            String userMessage
    ) {
    }

    record AvatarReply(String content, String emotion, String action) {
    }

    record PresentationContext(
            String scenarioName,
            String jobRole,
            String objective,
            String locale,
            String channel,
            String deliveryMode
    ) {
    }

    record PresentationResult(String content, String modelName) {
    }

    record EvaluationResult(
            Map<String, BigDecimal> scores,
            List<String> feedback,
            String modelName,
            String rubricVersion
    ) {
    }
}
