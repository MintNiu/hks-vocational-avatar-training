package com.xihack.vocational.domain.model;

import java.time.LocalDateTime;

public record ConversationMessage(
        Long id,
        Long sessionId,
        Speaker speaker,
        InputType inputType,
        String content,
        LocalDateTime createdAt
) {
}
