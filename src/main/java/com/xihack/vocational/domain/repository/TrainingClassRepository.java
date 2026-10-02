package com.xihack.vocational.domain.repository;

import com.xihack.vocational.domain.model.TrainingClass;

import java.util.List;
import java.util.Optional;

/**
 * 班级聚合持久化端口。
 */
public interface TrainingClassRepository {

    TrainingClass save(TrainingClass trainingClass);

    List<TrainingClass> findAll();

    Optional<TrainingClass> findById(Long classId);
}
