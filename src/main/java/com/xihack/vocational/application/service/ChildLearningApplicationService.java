package com.xihack.vocational.application.service;

import com.xihack.vocational.common.BusinessException;
import com.xihack.vocational.common.ErrorCode;
import com.xihack.vocational.domain.model.ChildChatRecord;
import com.xihack.vocational.domain.model.ChildProfile;
import com.xihack.vocational.domain.model.ChildTrainingReport;
import com.xihack.vocational.domain.model.TrainingClass;
import com.xihack.vocational.domain.repository.ChildLearningRepository;
import com.xihack.vocational.domain.repository.ChildProfileRepository;
import com.xihack.vocational.domain.repository.TrainingClassRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 幼教工作台应用服务，集中编排班级、幼儿档案、聊天记录和家长报告查询。
 *
 * <p>首版不做登录和权限校验，guardianId 只用于报告查询时校验家长与幼儿档案的业务关联。</p>
 */
@Service
public class ChildLearningApplicationService {

    private final TrainingClassRepository trainingClassRepository;
    private final ChildProfileRepository childProfileRepository;
    private final ChildLearningRepository childLearningRepository;

    public ChildLearningApplicationService(
            TrainingClassRepository trainingClassRepository,
            ChildProfileRepository childProfileRepository,
            ChildLearningRepository childLearningRepository
    ) {
        this.trainingClassRepository = trainingClassRepository;
        this.childProfileRepository = childProfileRepository;
        this.childLearningRepository = childLearningRepository;
    }

    @Transactional
    public TrainingClass createClass(String name, String teacherName, String description) {
        return trainingClassRepository.save(new TrainingClass(
                null,
                required(name, "班级名称不能为空"),
                optional(teacherName),
                optional(description),
                LocalDateTime.now()
        ));
    }

    @Transactional(readOnly = true)
    public List<TrainingClass> listClasses() {
        return trainingClassRepository.findAll();
    }

    @Transactional
    public ChildProfile createChild(
            Long classId,
            String name,
            Long guardianId,
            String guardianName
    ) {
        requireClass(classId);
        return childProfileRepository.save(new ChildProfile(
                null,
                classId,
                required(name, "幼儿姓名不能为空"),
                guardianId,
                optional(guardianName),
                LocalDateTime.now()
        ));
    }

    @Transactional(readOnly = true)
    public List<ChildProfile> listChildren(Long classId) {
        requireClass(classId);
        return childProfileRepository.findByClassId(classId);
    }

    @Transactional(readOnly = true)
    public List<ChildChatRecord> chatRecords(Long childId) {
        requireChild(childId);
        return childLearningRepository.findChatRecords(childId);
    }

    @Transactional(readOnly = true)
    public List<ChildTrainingReport> reports(Long childId, Long guardianId) {
        ChildProfile child = requireChild(childId);
        if (guardianId != null && !guardianId.equals(child.guardianId())) {
            // 没有登录体系时仍然避免通过错误 guardianId 读取其他幼儿报告。
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "幼儿档案不存在");
        }
        return childLearningRepository.findReports(childId, guardianId);
    }

    private TrainingClass requireClass(Long classId) {
        if (classId == null) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "班级编号不能为空");
        }
        return trainingClassRepository.findById(classId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "班级不存在"));
    }

    private ChildProfile requireChild(Long childId) {
        if (childId == null) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "幼儿编号不能为空");
        }
        return childProfileRepository.findById(childId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "幼儿档案不存在"));
    }

    private String required(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, message);
        }
        return value.trim();
    }

    private String optional(String value) {
        return value == null ? "" : value.trim();
    }
}
