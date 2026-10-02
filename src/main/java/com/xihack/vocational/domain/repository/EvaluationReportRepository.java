package com.xihack.vocational.domain.repository;

import com.xihack.vocational.domain.model.EvaluationReport;

import java.util.Optional;

public interface EvaluationReportRepository {

    EvaluationReport save(EvaluationReport report);

    Optional<EvaluationReport> findLatestBySessionId(Long sessionId);
}
