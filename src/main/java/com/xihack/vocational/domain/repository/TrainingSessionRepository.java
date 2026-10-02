package com.xihack.vocational.domain.repository;

import com.xihack.vocational.domain.model.ConversationMessage;
import com.xihack.vocational.domain.model.TrainingSession;
import com.xihack.vocational.domain.model.TrainingSessionSummary;

import java.util.List;
import java.util.Optional;

public interface TrainingSessionRepository {

    TrainingSession save(TrainingSession session);

    Optional<TrainingSession> findById(Long sessionId);

    /**
     * 查询学员的历史实训摘要。
     */
    List<TrainingSessionSummary> findByUserId(Long userId);

    void saveMessage(ConversationMessage message);

    List<ConversationMessage> findMessages(Long sessionId);

    void update(TrainingSession session);
}
