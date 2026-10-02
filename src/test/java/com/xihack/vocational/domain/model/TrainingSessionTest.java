package com.xihack.vocational.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 实训会话聚合的状态变更测试。
 */
class TrainingSessionTest {

    @Test
    void startShouldCreateActiveSession() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 10, 2, 13, 30);

        TrainingSession session = TrainingSession.start(1L, 2L, 3L, startedAt);

        assertThat(session.getStatus()).isEqualTo(SessionStatus.ACTIVE);
        assertThat(session.isActive()).isTrue();
        assertThat(session.getCompletedAt()).isNull();
        assertThat(session.getStartedAt()).isEqualTo(startedAt);
    }

    @Test
    void completeShouldBeIdempotent() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 10, 2, 13, 30);
        LocalDateTime completedAt = startedAt.plusMinutes(5);
        LocalDateTime secondCompletedAt = completedAt.plusMinutes(1);
        TrainingSession session = TrainingSession.start(1L, 2L, 3L, startedAt);

        session.complete(completedAt);
        session.complete(secondCompletedAt);

        assertThat(session.getStatus()).isEqualTo(SessionStatus.COMPLETED);
        assertThat(session.isActive()).isFalse();
        assertThat(session.getCompletedAt()).isEqualTo(completedAt);
    }
}
