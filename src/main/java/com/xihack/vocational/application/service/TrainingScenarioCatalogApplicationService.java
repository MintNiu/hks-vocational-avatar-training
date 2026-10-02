package com.xihack.vocational.application.service;

import com.xihack.vocational.domain.model.TrainingScenario;
import com.xihack.vocational.domain.repository.TrainingScenarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 学员端场景目录应用服务。
 */
@Service
public class TrainingScenarioCatalogApplicationService {

    private final TrainingScenarioRepository scenarioRepository;

    public TrainingScenarioCatalogApplicationService(TrainingScenarioRepository scenarioRepository) {
        this.scenarioRepository = scenarioRepository;
    }

    /**
     * 查询当前可用的场景目录。
     *
     * @return 启用场景
     */
    @Transactional(readOnly = true)
    public List<TrainingScenario> listEnabled() {
        return scenarioRepository.findEnabled();
    }
}
