package com.xihack.vocational.interfaces.rest.progress;

import com.xihack.vocational.application.service.TrainingHistoryApplicationService;
import com.xihack.vocational.common.ApiResponse;
import com.xihack.vocational.domain.model.TrainingSessionSummary;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 学员学习档案 REST 适配器。
 */
@RestController
@RequestMapping("/api/v1/users")
public class TrainingProgressController {

    private final TrainingHistoryApplicationService applicationService;

    public TrainingProgressController(TrainingHistoryApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    /**
     * 查询学员的历史实训记录。
     *
     * @param userId 学员编号
     * @return 学习档案
     */
    @GetMapping("/{userId}/training-history")
    public ApiResponse<TrainingProgressRestDto.HistoryResponse> history(@PathVariable Long userId) {
        return ApiResponse.ok(new TrainingProgressRestDto.HistoryResponse(
                applicationService.list(userId).stream().map(this::toResponse).toList()
        ));
    }

    private TrainingProgressRestDto.SessionSummaryResponse toResponse(TrainingSessionSummary item) {
        return new TrainingProgressRestDto.SessionSummaryResponse(
                item.sessionId(),
                item.scenarioName(),
                item.jobRole(),
                item.status().name(),
                item.startedAt(),
                item.completedAt(),
                item.totalScore(),
                item.reportCreatedAt()
        );
    }
}
