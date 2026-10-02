package com.xihack.vocational.application.command;

public record SendTrainingMessageCommand(Long sessionId, String content, String inputType) {
}
