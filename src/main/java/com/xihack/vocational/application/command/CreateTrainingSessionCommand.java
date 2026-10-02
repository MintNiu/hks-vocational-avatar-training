package com.xihack.vocational.application.command;

public record CreateTrainingSessionCommand(Long userId, Long scenarioId, Long childId) {

    /**
     * 保留企业实训原有构造方式，childId 为空时行为与旧版本完全一致。
     */
    public CreateTrainingSessionCommand(Long userId, Long scenarioId) {
        this(userId, scenarioId, null);
    }
}
