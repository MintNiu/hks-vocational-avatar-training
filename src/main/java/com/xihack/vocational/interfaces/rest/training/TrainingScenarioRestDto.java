package com.xihack.vocational.interfaces.rest.training;

import java.util.List;

/**
 * 学员端实训场景接口 DTO。
 */
public final class TrainingScenarioRestDto {

    private TrainingScenarioRestDto() {
    }

    public record ScenarioResponse(
            Long id,
            String name,
            String jobRole,
            String objective,
            String avatarName
    ) {
    }

    public record ScenarioListResponse(List<ScenarioResponse> items) {
    }
}
