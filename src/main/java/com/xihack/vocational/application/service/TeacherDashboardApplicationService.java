package com.xihack.vocational.application.service;

import com.xihack.vocational.common.BusinessException;
import com.xihack.vocational.common.ErrorCode;
import com.xihack.vocational.domain.model.TrainingDashboard;
import com.xihack.vocational.domain.model.TrainingScenarioSummary;
import com.xihack.vocational.domain.model.TrainingScenarioDraft;
import com.xihack.vocational.domain.repository.TrainingDashboardRepository;
import com.xihack.vocational.domain.repository.TrainingScenarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 教师端工作台应用服务，编排统计读取和场景启停操作。
 */
@Service
public class TeacherDashboardApplicationService {

    private final TrainingDashboardRepository dashboardRepository;
    private final TrainingScenarioRepository scenarioRepository;

    public TeacherDashboardApplicationService(
            TrainingDashboardRepository dashboardRepository,
            TrainingScenarioRepository scenarioRepository
    ) {
        this.dashboardRepository = dashboardRepository;
        this.scenarioRepository = scenarioRepository;
    }

    /**
     * 查询教师端概览数据。
     *
     * @return 概览数据
     */
    @Transactional(readOnly = true)
    public TrainingDashboard dashboard() {
        return dashboardRepository.load();
    }

    /**
     * 查询场景目录。
     *
     * @return 场景目录
     */
    @Transactional(readOnly = true)
    public List<TrainingScenarioSummary> scenarios() {
        return scenarioRepository.findAll();
    }

    /**
     * 创建新的实训场景。
     *
     * @param draft 场景基本信息
     * @return 新场景
     */
    @Transactional
    public TrainingScenarioSummary createScenario(TrainingScenarioDraft draft) {
        return scenarioRepository.create(draft);
    }

    /**
     * 更新场景基本信息。
     *
     * @param scenarioId 场景编号
     * @param draft 场景基本信息
     */
    @Transactional
    public void updateScenario(Long scenarioId, TrainingScenarioDraft draft) {
        if (!scenarioRepository.update(scenarioId, draft)) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "实训场景不存在");
        }
    }

    /**
     * 修改场景是否允许学员使用。
     *
     * @param scenarioId 场景编号
     * @param enabled 是否启用
     */
    @Transactional
    public void updateScenarioEnabled(Long scenarioId, boolean enabled) {
        if (!scenarioRepository.updateEnabled(scenarioId, enabled)) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "实训场景不存在");
        }
    }
}
