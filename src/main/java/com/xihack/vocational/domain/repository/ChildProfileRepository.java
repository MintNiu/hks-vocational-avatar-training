package com.xihack.vocational.domain.repository;

import com.xihack.vocational.domain.model.ChildProfile;

import java.util.List;
import java.util.Optional;

/**
 * 幼儿档案持久化端口。
 */
public interface ChildProfileRepository {

    ChildProfile save(ChildProfile childProfile);

    Optional<ChildProfile> findById(Long childId);

    List<ChildProfile> findByClassId(Long classId);
}
