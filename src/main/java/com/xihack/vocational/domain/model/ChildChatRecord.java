package com.xihack.vocational.domain.model;

import java.time.LocalDateTime;

/**
 * 幼儿聊天记录视图，把消息和场景信息组合起来供教师查看。
 */
public record ChildChatRecord(
        Long childId,
        Long sessionId,
        Long messageId,
        String scenarioName,
        Speaker speaker,
        InputType inputType,
        String content,
        LocalDateTime createdAt
) {
}
