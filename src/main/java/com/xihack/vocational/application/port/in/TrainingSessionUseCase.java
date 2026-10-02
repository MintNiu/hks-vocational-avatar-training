package com.xihack.vocational.application.port.in;

import com.xihack.vocational.application.command.CreateTrainingSessionCommand;
import com.xihack.vocational.application.command.SendTrainingMessageCommand;
import com.xihack.vocational.domain.model.ConversationMessage;
import com.xihack.vocational.domain.model.EvaluationReport;
import com.xihack.vocational.domain.model.FacialMonitoringEvent;
import com.xihack.vocational.domain.model.TrainingSession;

import java.util.List;

public interface TrainingSessionUseCase {

    TrainingSession create(CreateTrainingSessionCommand command);

    ConversationMessage sendMessage(SendTrainingMessageCommand command);

    EvaluationReport evaluate(Long sessionId);

    /**
     * 完成会话并结合面部监测事件生成评分报告。
     *
     * @param sessionId 实训会话编号
     * @param monitoringEvents 学员作答期间采集的面部状态事件
     * @return 评分报告
     */
    EvaluationReport evaluate(Long sessionId, List<FacialMonitoringEvent> monitoringEvents);

    EvaluationReport getReport(Long sessionId);
}
