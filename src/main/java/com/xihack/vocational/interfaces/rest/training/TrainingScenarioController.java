package com.xihack.vocational.interfaces.rest.training;

import com.xihack.vocational.application.service.TrainingScenarioCatalogApplicationService;
import com.xihack.vocational.common.ApiResponse;
import com.xihack.vocational.domain.model.TrainingScenario;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 学员端实训场景目录 REST 适配器。
 */
@RestController
@RequestMapping("/api/v1/training-scenarios")
public class TrainingScenarioController {

    private final TrainingScenarioCatalogApplicationService applicationService;

    public TrainingScenarioController(TrainingScenarioCatalogApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    /**
     * 查询当前允许学员使用的实训场景。
     *
     * @return 已启用场景列表
     */
    @GetMapping
    public ApiResponse<TrainingScenarioRestDto.ScenarioListResponse> listEnabled() {
        List<TrainingScenarioRestDto.ScenarioResponse> items = applicationService.listEnabled().stream()
                .map(this::toResponse)
                .toList();
        return ApiResponse.ok(new TrainingScenarioRestDto.ScenarioListResponse(items));
    }

    private TrainingScenarioRestDto.ScenarioResponse toResponse(TrainingScenario scenario) {
        return new TrainingScenarioRestDto.ScenarioResponse(
                scenario.id(),
                scenario.name(),
                scenario.jobRole(),
                scenario.objective(),
                scenario.avatarName()
        );
    }
}
