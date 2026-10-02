package com.xihack.vocational.interfaces.rest.teacher;

import com.xihack.vocational.application.service.TeacherDashboardApplicationService;
import com.xihack.vocational.common.ApiResponse;
import com.xihack.vocational.domain.model.TrainingDashboard;
import com.xihack.vocational.domain.model.TrainingScenarioDraft;
import com.xihack.vocational.domain.model.TrainingScenarioSummary;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 教师端工作台 REST 适配器。
 */
@RestController
@RequestMapping("/api/v1/teacher")
public class TeacherDashboardController {

    private final TeacherDashboardApplicationService applicationService;

    public TeacherDashboardController(TeacherDashboardApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @GetMapping("/dashboard")
    public ApiResponse<TeacherDashboardRestDto.DashboardResponse> dashboard() {
        return ApiResponse.ok(toDashboardResponse(applicationService.dashboard()));
    }

    @GetMapping("/scenarios")
    public ApiResponse<List<TeacherDashboardRestDto.ScenarioResponse>> scenarios() {
        return ApiResponse.ok(applicationService.scenarios().stream()
                .map(this::toScenarioResponse)
                .toList());
    }

    @PostMapping("/scenarios")
    public ApiResponse<TeacherDashboardRestDto.ScenarioResponse> createScenario(
            @Valid @RequestBody TeacherDashboardRestDto.ScenarioRequest request
    ) {
        TrainingScenarioSummary scenario = applicationService.createScenario(toDraft(request));
        return ApiResponse.ok(toScenarioResponse(scenario));
    }

    @PutMapping("/scenarios/{scenarioId}")
    public ApiResponse<Void> updateScenario(
            @PathVariable Long scenarioId,
            @Valid @RequestBody TeacherDashboardRestDto.ScenarioRequest request
    ) {
        applicationService.updateScenario(scenarioId, toDraft(request));
        return ApiResponse.ok(null);
    }

    @PatchMapping("/scenarios/{scenarioId}/enabled")
    public ApiResponse<Void> updateEnabled(
            @PathVariable Long scenarioId,
            @Valid @RequestBody TeacherDashboardRestDto.EnabledRequest request
    ) {
        applicationService.updateScenarioEnabled(scenarioId, request.enabled());
        return ApiResponse.ok(null);
    }

    private TeacherDashboardRestDto.DashboardResponse toDashboardResponse(TrainingDashboard dashboard) {
        return new TeacherDashboardRestDto.DashboardResponse(
                dashboard.totalSessions(),
                dashboard.completedSessions(),
                dashboard.averageScore(),
                dashboard.activeScenarios(),
                dashboard.recentSessions().stream()
                        .map(item -> new TeacherDashboardRestDto.RecentSessionResponse(
                                item.sessionId(),
                                item.learnerName(),
                                item.scenarioName(),
                                item.status(),
                                item.startedAt(),
                                item.totalScore()
                        ))
                        .toList()
        );
    }

    private TeacherDashboardRestDto.ScenarioResponse toScenarioResponse(TrainingScenarioSummary scenario) {
        return new TeacherDashboardRestDto.ScenarioResponse(
                scenario.id(),
                scenario.name(),
                scenario.jobRole(),
                scenario.objective(),
                scenario.avatarName(),
                scenario.enabled(),
                scenario.createdAt()
        );
    }

    private TrainingScenarioDraft toDraft(TeacherDashboardRestDto.ScenarioRequest request) {
        return new TrainingScenarioDraft(
                request.name().trim(),
                request.jobRole().trim(),
                request.objective().trim(),
                request.avatarName().trim()
        );
    }
}
