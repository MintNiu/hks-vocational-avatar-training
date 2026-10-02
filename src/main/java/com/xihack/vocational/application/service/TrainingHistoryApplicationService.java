package com.xihack.vocational.application.service;

import com.xihack.vocational.common.BusinessException;
import com.xihack.vocational.common.ErrorCode;
import com.xihack.vocational.domain.model.TrainingSessionSummary;
import com.xihack.vocational.domain.repository.TrainingSessionRepository;
import com.xihack.vocational.domain.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 学员学习档案应用服务。
 */
@Service
public class TrainingHistoryApplicationService {

    private final UserRepository userRepository;
    private final TrainingSessionRepository sessionRepository;

    public TrainingHistoryApplicationService(
            UserRepository userRepository,
            TrainingSessionRepository sessionRepository
    ) {
        this.userRepository = userRepository;
        this.sessionRepository = sessionRepository;
    }

    /**
     * 查询指定学员的历史实训摘要。
     *
     * @param userId 学员编号
     * @return 历史实训
     */
    @Transactional(readOnly = true)
    public List<TrainingSessionSummary> list(Long userId) {
        if (!userRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "学员不存在");
        }
        return sessionRepository.findByUserId(userId);
    }
}
