package com.xihack.vocational.infrastructure.ai;

import com.xihack.vocational.application.port.out.LlmGateway;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 本地演示模型的场景回归测试，确保前端未配置 real-ai 时也能演示完整业务。
 */
class MockLlmGatewayTest {

    private final MockLlmGateway gateway = new MockLlmGateway();

    @Test
    void enterpriseScenariosShouldUseDifferentRoleReplies() {
        LlmGateway.AvatarReply sales = gateway.reply(context("销售需求挖掘", "我想买东西"));
        LlmGateway.AvatarReply replacement = gateway.reply(context("售后换货沟通", "商品有问题"));
        LlmGateway.AvatarReply vip = gateway.reply(context("高价值客户接待", "我到店了"));

        assertThat(sales.content()).contains("预算", "使用场景");
        assertThat(replacement.content()).contains("换货", "购买时间");
        assertThat(vip.content()).contains("体验", "效率");
        assertThat(sales.content()).doesNotContain("投诉");
        assertThat(replacement.content()).doesNotContain("投诉");
    }

    @Test
    void childChatShouldProtectPersonalDataAndEscalateDistress() {
        LlmGateway.AvatarReply privateData = gateway.reply(context("幼儿陪伴聊天", "我的电话是 123"));
        LlmGateway.AvatarReply distress = gateway.reply(context("幼儿陪伴聊天", "我受伤了，很疼"));

        assertThat(privateData.content()).contains("老师或家长");
        assertThat(privateData.action()).isEqualTo("ESCALATE_ADULT");
        assertThat(distress.content()).contains("马上告诉");
        assertThat(distress.action()).isEqualTo("ESCALATE_ADULT");
    }

    @Test
    void childFollowUpShouldAskOnlyOneSimpleQuestion() {
        LlmGateway.AvatarReply reply = gateway.reply(context("幼儿陪伴聊天", "我喜欢画画"));

        assertThat(reply.content()).contains("？");
        assertThat(reply.content().chars().filter(character -> character == '？').count()).isEqualTo(1);
        assertThat(reply.content()).doesNotContain("姓名", "住址", "学校", "电话");
    }

    private LlmGateway.ReplyContext context(String scenarioName, String userMessage) {
        return new LlmGateway.ReplyContext(scenarioName, "完成训练目标", List.of(), userMessage);
    }
}
