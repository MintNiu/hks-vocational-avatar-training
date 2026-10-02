package com.xihack.vocational.domain.model;

import java.time.LocalDateTime;

/**
 * 实训会话聚合根，负责维护会话状态和生命周期。
 */
public final class TrainingSession {

    private final Long id;
    private final Long userId;
    private final Long scenarioId;
    private final Long childId;
    private final LocalDateTime startedAt;
    private SessionStatus status;
    private LocalDateTime completedAt;

    private TrainingSession(
            Long id,
            Long userId,
            Long scenarioId,
            Long childId,
            SessionStatus status,
            LocalDateTime startedAt,
            LocalDateTime completedAt
    ) {
        this.id = id;
        this.userId = userId;
        this.scenarioId = scenarioId;
        this.childId = childId;
        this.status = status;
        this.startedAt = startedAt;
        this.completedAt = completedAt;
    }

    /**
     * 创建一个新的进行中会话。
     *
     * @param id 会话编号，新建时可以为空
     * @param userId 学员编号
     * @param scenarioId 实训场景编号
     * @param startedAt 开始时间
     * @return 实训会话聚合
     */
    public static TrainingSession start(Long id, Long userId, Long scenarioId, LocalDateTime startedAt) {
        return start(id, userId, scenarioId, null, startedAt);
    }

    /**
     * 创建关联幼儿档案的聊天会话。企业培训传入空 childId 即可复用同一聚合。
     */
    public static TrainingSession start(
            Long id,
            Long userId,
            Long scenarioId,
            Long childId,
            LocalDateTime startedAt
    ) {
        return new TrainingSession(id, userId, scenarioId, childId, SessionStatus.ACTIVE, startedAt, null);
    }

    /**
     * 从持久化数据恢复会话聚合。
     *
     * @param id 会话编号
     * @param userId 学员编号
     * @param scenarioId 实训场景编号
     * @param status 会话状态
     * @param startedAt 开始时间
     * @param completedAt 完成时间
     * @return 实训会话聚合
     */
    public static TrainingSession restore(
            Long id,
            Long userId,
            Long scenarioId,
            SessionStatus status,
            LocalDateTime startedAt,
            LocalDateTime completedAt
    ) {
        return restore(id, userId, scenarioId, null, status, startedAt, completedAt);
    }

    /**
     * 从持久化数据恢复带幼儿关联的会话。
     */
    public static TrainingSession restore(
            Long id,
            Long userId,
            Long scenarioId,
            Long childId,
            SessionStatus status,
            LocalDateTime startedAt,
            LocalDateTime completedAt
    ) {
        return new TrainingSession(id, userId, scenarioId, childId, status, startedAt, completedAt);
    }

    /**
     * 完成实训会话。重复完成操作保持幂等。
     *
     * @param completedAt 完成时间
     */
    public void complete(LocalDateTime completedAt) {
        if (status == SessionStatus.COMPLETED) {
            return;
        }
        status = SessionStatus.COMPLETED;
        this.completedAt = completedAt;
    }

    /**
     * 判断会话是否仍可接受学员输入。
     *
     * @return 会话是否处于进行中状态
     */
    public boolean isActive() {
        return status == SessionStatus.ACTIVE;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getScenarioId() {
        return scenarioId;
    }

    public Long getChildId() {
        return childId;
    }

    public SessionStatus getStatus() {
        return status;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }
}
