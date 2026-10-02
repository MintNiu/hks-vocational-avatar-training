package com.xihack.vocational.infrastructure.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MiniMax 场景系统提示词约束测试，不需要真实 API 密钥即可验证角色分流。
 */
class MiniMaxRoleInstructionTest {

    @Test
    void enterpriseRoleInstructionsShouldMatchScenario() {
        assertThat(MiniMaxLlmGateway.roleInstruction("销售需求挖掘"))
                .contains("预算", "潜在顾客")
                .doesNotContain("投诉处理");
        assertThat(MiniMaxLlmGateway.roleInstruction("售后换货沟通"))
                .contains("换货", "购买时间");
        assertThat(MiniMaxLlmGateway.roleInstruction("高价值客户接待"))
                .contains("体验和效率", "个性化接待");
    }

    @Test
    void childRoleInstructionShouldDefineSafetyAndConversationLimits() {
        String instruction = MiniMaxLlmGateway.roleInstruction("幼儿陪伴聊天");

        assertThat(instruction)
                .contains("一次只问一个问题", "不索要或复述", "家长或老师", "不对幼儿进行能力评分");
    }

    @Test
    void childSensitiveMessageShouldBeHandledBeforeCallingModel() {
        assertThat(MiniMaxLlmGateway.childSafetyReply("我的电话是 13800138000"))
                .contains("重要信息", "家长或老师");
        assertThat(MiniMaxLlmGateway.childSafetyReply("我摔伤了，很害怕"))
                .contains("马上告诉身边的家长或老师");
        assertThat(MiniMaxLlmGateway.childSafetyReply("我喜欢小猫"))
                .isNull();
    }
}
