package com.xihack.vocational.domain.repository;

import com.xihack.vocational.domain.model.ChildChatRecord;
import com.xihack.vocational.domain.model.ChildTrainingReport;

import java.util.List;

/**
 * 幼儿聊天与报告查询端口，供教师工作台和家长查看页面复用。
 */
public interface ChildLearningRepository {

    List<ChildChatRecord> findChatRecords(Long childId);

    List<ChildTrainingReport> findReports(Long childId, Long guardianId);
}
