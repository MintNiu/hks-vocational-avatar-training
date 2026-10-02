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
        String message = context.userMessage() == null ? "" : context.userMessage().trim();
        if ("幼儿陪伴聊天".equals(context.scenarioName())) {
            if (containsAny(message, "电话", "手机", "住址", "地址", "学校", "姓名", "密码")) {
                return new AvatarReply(
                        "这个问题先不回答哦。请把重要信息告诉身边的老师或家长。",
                        "PROTECTIVE",
                        "ESCALATE_ADULT"
                );
            }
            if (containsAny(message, "害怕", "受伤", "疼", "难受", "不舒服", "哭")) {
                return new AvatarReply(
                        "我听见你不舒服了。请马上告诉身边的老师或家长，可以吗？",
                        "CARING",
                        "ESCALATE_ADULT"
                );
            }
            return new AvatarReply(
                    childFollowUp(message),
                    "WARM",
                    "FOLLOW_INTEREST"
            );
        }
        return switch (context.scenarioName()) {
            case "顾客投诉处理" -> new AvatarReply(
                    containsAny(message, "退", "投诉", "坏", "不满")
                            ? "很抱歉给您带来不便。我会先记录问题并确认商品和订单情况，再说明可行的处理方式。"
                            : "我先听您说明具体情况，请问最需要我们解决的是哪一项问题？",
                    "CALM", "ASK_REQUIREMENT");
            case "销售需求挖掘" -> new AvatarReply(
                    "我正在挑选合适的方案。请问您的预算和主要使用场景分别是什么？",
                    "CURIOUS", "ASK_BUDGET_AND_SCENE");
            case "售后换货沟通" -> new AvatarReply(
                    "我可以协助确认换货流程。请问商品目前遇到的具体问题，以及购买时间是什么？",
                    "CALM", "CONFIRM_REPLACEMENT_CONDITION");
            case "高价值客户接待" -> new AvatarReply(
                    "欢迎您到店。我想先了解您的优先需求，今天更关注体验、效率，还是专属方案？",
                    "WARM", "DISCOVER_PREFERENCE");
            default -> new AvatarReply(
                    "我先确认一下您的主要需求，再结合本场景目标给出下一步建议。您最希望解决什么问题？",
                    "CALM", "ASK_REQUIREMENT");
        };
    }

    private String childFollowUp(String message) {
        if (containsAny(message, "画", "颜色", "画画")) {
            return "画画听起来很有趣。你最喜欢画什么呢？";
        }
        if (containsAny(message, "动物", "小狗", "小猫")) {
            return "你喜欢小动物。你最想和哪一种动物做朋友呢？";
        }
        if (containsAny(message, "游戏", "玩")) {
            return "玩游戏真开心。你现在最喜欢玩什么呢？";
        }
        return "听起来你很喜欢这个。你最喜欢它的哪一个地方呢？";
    }

    private boolean containsAny(String message, String... keywords) {
        for (String keyword : keywords) {
            if (message.contains(keyword)) {
                return true;
            }
        }
        return false;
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
