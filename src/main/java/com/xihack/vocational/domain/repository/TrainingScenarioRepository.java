package com.xihack.vocational.domain.repository;

import com.xihack.vocational.domain.model.TrainingScenario;
import com.xihack.vocational.domain.model.TrainingScenarioDraft;
import com.xihack.vocational.domain.model.TrainingScenarioSummary;

import java.util.List;
import java.util.Optional;

public interface TrainingScenarioRepository {

    Optional<TrainingScenario> findEnabledById(Long scenarioId);

    /**
     * 查询所有已启用的场景，供学员端选择。
     */
    List<TrainingScenario> findEnabled();

    /**
     * 查询教师端场景目录。
     */
    List<TrainingScenarioSummary> findAll();

    /**
     * 新增一个实训场景。
     */
    TrainingScenarioSummary create(TrainingScenarioDraft draft);

    /**
     * 更新场景基本信息。
     */
    boolean update(Long scenarioId, TrainingScenarioDraft draft);

    /**
     * 修改场景启用状态。
     */
    boolean updateEnabled(Long scenarioId, boolean enabled);
}
