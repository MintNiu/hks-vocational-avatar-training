package com.xihack.vocational.interfaces.rest.child;

import com.xihack.vocational.application.service.ChildLearningApplicationService;
import com.xihack.vocational.common.ApiResponse;
import com.xihack.vocational.domain.model.ChildChatRecord;
import com.xihack.vocational.domain.model.ChildProfile;
import com.xihack.vocational.domain.model.ChildTrainingReport;
import com.xihack.vocational.domain.model.TrainingClass;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 幼教工作台接口：班级管理、幼儿聊天记录和家长报告查询。
 *
 * <p>接口暂不接入权限中间件，便于演示闭环；guardianId 由业务服务做档案关联校验。</p>
 */
@RestController
@RequestMapping("/api/v1")
public class ChildLearningController {

    private final ChildLearningApplicationService applicationService;

    public ChildLearningController(ChildLearningApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @PostMapping("/classes")
    public ApiResponse<ClassResponse> createClass(@Valid @RequestBody ClassRequest request) {
        return ApiResponse.ok(toClassResponse(applicationService.createClass(
                request.name(), request.teacherName(), request.description()
        )));
    }

    @GetMapping("/classes")
    public ApiResponse<List<ClassResponse>> listClasses() {
        return ApiResponse.ok(applicationService.listClasses().stream()
                .map(this::toClassResponse)
                .toList());
    }

    @PostMapping("/classes/{classId}/children")
    public ApiResponse<ChildResponse> createChild(
            @PathVariable Long classId,
            @Valid @RequestBody ChildRequest request
    ) {
        return ApiResponse.ok(toChildResponse(applicationService.createChild(
                classId, request.name(), request.guardianId(), request.guardianName()
        )));
    }

    @GetMapping("/classes/{classId}/children")
    public ApiResponse<List<ChildResponse>> listChildren(@PathVariable Long classId) {
        return ApiResponse.ok(applicationService.listChildren(classId).stream()
                .map(this::toChildResponse)
                .toList());
    }

    @GetMapping("/children/{childId}/chat-records")
    public ApiResponse<List<ChatRecordResponse>> chatRecords(@PathVariable Long childId) {
        return ApiResponse.ok(applicationService.chatRecords(childId).stream()
                .map(this::toChatRecordResponse)
                .toList());
    }

    @GetMapping("/children/{childId}/reports")
    public ApiResponse<List<ReportResponse>> reports(
            @PathVariable Long childId,
            @RequestParam(required = false) Long guardianId
    ) {
        return ApiResponse.ok(applicationService.reports(childId, guardianId).stream()
                .map(this::toReportResponse)
                .toList());
    }

    private ClassResponse toClassResponse(TrainingClass item) {
        return new ClassResponse(item.id(), item.name(), item.teacherName(), item.description(), item.createdAt());
    }

    private ChildResponse toChildResponse(ChildProfile item) {
        return new ChildResponse(
                item.id(), item.classId(), item.name(), item.guardianId(), item.guardianName(), item.createdAt()
        );
    }

    private ChatRecordResponse toChatRecordResponse(ChildChatRecord item) {
        return new ChatRecordResponse(
                item.childId(), item.sessionId(), item.messageId(), item.scenarioName(),
                item.speaker().name(), item.inputType().name(), item.content(), item.createdAt()
        );
    }

    private ReportResponse toReportResponse(ChildTrainingReport item) {
        // 家长报告只展示聊天摘要和异常反馈，幼儿课堂不返回能力评分。
        return new ReportResponse(
                item.childId(), item.sessionId(), item.scenarioName(), null, item.feedback(),
                item.modelName(), item.rubricVersion(), item.createdAt()
        );
    }

    public record ClassRequest(
            @NotBlank String name,
            String teacherName,
            String description
    ) {
    }

    public record ChildRequest(
            @NotBlank String name,
            Long guardianId,
            String guardianName
    ) {
    }

    public record ClassResponse(
            Long id,
            String name,
            String teacherName,
            String description,
            LocalDateTime createdAt
    ) {
    }

    public record ChildResponse(
            Long id,
            Long classId,
            String name,
            Long guardianId,
            String guardianName,
            LocalDateTime createdAt
    ) {
    }

    public record ChatRecordResponse(
            Long childId,
            Long sessionId,
            Long messageId,
            String scenarioName,
            String speaker,
            String inputType,
            String content,
            LocalDateTime createdAt
    ) {
    }

    public record ReportResponse(
            Long childId,
            Long sessionId,
            String scenarioName,
            BigDecimal totalScore,
            List<String> feedback,
            String modelName,
            String rubricVersion,
            LocalDateTime createdAt
    ) {
    }
}
