package com.xihack.vocational.infrastructure.ai;

import com.xihack.vocational.application.port.out.LlmGateway;
import com.xihack.vocational.domain.model.ConversationMessage;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 本地演示用 AI 适配器。
 *
 * <p>比赛前端和接口联调阶段使用该实现，接入真实模型时替换为供应商适配器。</p>
 */
@Component
@Profile("!real-ai")
public class MockLlmGateway implements LlmGateway {

    @Override
    /**
     * 生成可重复的演示回复。
     *
     * @param context 对话上下文
     * @return 数字人回复
     */
    public AvatarReply reply(ReplyContext context) {
        if ("幼儿陪伴聊天".equals(context.scenarioName())) {
            return new AvatarReply(
                    "听起来你很喜欢这个。你最喜欢它的哪一个地方呢？",
                    "WARM",
                    "FOLLOW_INTEREST"
            );
        }
        String content = "我理解您的情况了。为了更准确地处理问题，我先确认一下您的主要需求，再为您推荐合适的解决方案。";
        if (context.userMessage().contains("退") || context.userMessage().contains("投诉")) {
            content = "很抱歉给您带来不便。我会先记录问题并确认商品和订单情况，然后为您说明可行的处理方式。";
        }
        return new AvatarReply(content, "CALM", "ASK_REQUIREMENT");
    }

    @Override
    /**
     * 生成本地演示用的多语言讲解脚本。
     *
     * @param context 内容资产上下文
     * @return 讲解脚本
     */
    public PresentationResult generatePresentation(PresentationContext context) {
        if ("en-US".equalsIgnoreCase(context.locale())) {
            return new PresentationResult(
                    "Hello, I am your digital career coach. In this practice, we will train "
                            + context.objective() + ". Please listen carefully, confirm the customer's needs, "
                            + "and recommend a clear next step.",
                    "mock-demo-model"
            );
        }
        return new PresentationResult(
                "大家好，我是职业数字人教练。今天我们练习「" + context.scenarioName() + "」。"
                        + "在这个" + context.channel() + "场景中，你需要" + context.objective()
                        + "。请先确认客户需求，再给出清晰、可执行的下一步方案。",
                "mock-demo-model"
        );
    }

    @Override
    /**
     * 生成可重复的演示评分。
     *
     * @param messages 完整对话
     * @return 评分结果
     */
    public EvaluationResult evaluate(List<ConversationMessage> messages) {
        long turns = messages.stream()
                .filter(message -> message.speaker().name().equals("USER"))
                .count();
        BigDecimal base = BigDecimal.valueOf(Math.min(95, 60 + turns * 5));
        Map<String, BigDecimal> scores = Map.of(
                "requirement_understanding", base,
                "communication", base.subtract(BigDecimal.valueOf(3)).max(BigDecimal.ZERO),
                "service_attitude", base.add(BigDecimal.valueOf(4)).min(BigDecimal.valueOf(100)),
                "conversion_ability", base.subtract(BigDecimal.valueOf(6)).max(BigDecimal.ZERO)
        );
        return new EvaluationResult(
                scores,
                List.of("建议先复述客户诉求，再给出两个可选解决方案。"),
                "mock-demo-model",
                "rubric-v1"
        );
    }
}
