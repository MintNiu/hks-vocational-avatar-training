CREATE TABLE IF NOT EXISTS users (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(80) NOT NULL,
    role VARCHAR(30) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS training_scenarios (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(120) NOT NULL,
    job_role VARCHAR(80) NOT NULL,
    objective TEXT NOT NULL,
    avatar_name VARCHAR(80) NOT NULL,
    rubric_json JSON NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 教师工作台的轻量班级与幼儿档案。首版不引入登录权限，guardian_id 只作为家长查看报告时的业务筛选标识。
CREATE TABLE IF NOT EXISTS training_classes (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(120) NOT NULL,
    teacher_name VARCHAR(80) NOT NULL DEFAULT '',
    description VARCHAR(500) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_training_class_created (created_at)
);

CREATE TABLE IF NOT EXISTS children (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    class_id BIGINT NOT NULL,
    name VARCHAR(80) NOT NULL,
    guardian_id BIGINT NULL,
    guardian_name VARCHAR(80) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_child_class FOREIGN KEY (class_id) REFERENCES training_classes(id),
    KEY idx_child_class (class_id),
    KEY idx_child_guardian (guardian_id)
);

CREATE TABLE IF NOT EXISTS training_sessions (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    scenario_id BIGINT NOT NULL,
    child_id BIGINT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    started_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP NULL,
    CONSTRAINT fk_session_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_session_scenario FOREIGN KEY (scenario_id) REFERENCES training_scenarios(id),
    CONSTRAINT fk_session_child FOREIGN KEY (child_id) REFERENCES children(id),
    KEY idx_session_child (child_id)
);

CREATE TABLE IF NOT EXISTS conversation_messages (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id BIGINT NOT NULL,
    speaker VARCHAR(20) NOT NULL,
    input_type VARCHAR(20) NOT NULL,
    content TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_message_session FOREIGN KEY (session_id) REFERENCES training_sessions(id)
);

CREATE TABLE IF NOT EXISTS evaluation_reports (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id BIGINT NOT NULL,
    -- 幼儿课堂只记录异常动作，五个评分字段对幼儿报告允许为空；企业实训仍写入完整评分。
    requirement_understanding DECIMAL(5,2) NULL,
    communication DECIMAL(5,2) NULL,
    service_attitude DECIMAL(5,2) NULL,
    conversion_ability DECIMAL(5,2) NULL,
    total_score DECIMAL(5,2) NULL,
    feedback_json JSON NOT NULL,
    model_name VARCHAR(80) NOT NULL,
    rubric_version VARCHAR(30) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_report_session FOREIGN KEY (session_id) REFERENCES training_sessions(id)
);

-- P6 生态工作台：把数字人讲解内容沉淀为可分发、可确权和可结算的内容资产。
CREATE TABLE IF NOT EXISTS ecosystem_content_assets (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    scenario_id BIGINT NOT NULL,
    name VARCHAR(160) NOT NULL,
    locale VARCHAR(20) NOT NULL DEFAULT 'zh-CN',
    channel VARCHAR(40) NOT NULL DEFAULT 'COURSE',
    delivery_mode VARCHAR(40) NOT NULL DEFAULT 'OFFLINE_CENTER',
    script_text TEXT NOT NULL,
    content_hash CHAR(64) NOT NULL,
    copyright_status VARCHAR(30) NOT NULL DEFAULT 'NOT_REGISTERED',
    copyright_tx_id VARCHAR(120) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_content_asset_scenario FOREIGN KEY (scenario_id) REFERENCES training_scenarios(id),
    UNIQUE KEY uk_content_asset_hash (content_hash),
    KEY idx_content_asset_scenario (scenario_id),
    KEY idx_content_asset_created (created_at)
);

CREATE TABLE IF NOT EXISTS mcn_distribution_links (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    asset_id BIGINT NOT NULL,
    creator_name VARCHAR(80) NOT NULL,
    channel VARCHAR(40) NOT NULL,
    distribution_code VARCHAR(80) NOT NULL,
    commission_rate DECIMAL(5,2) NOT NULL DEFAULT 10.00,
    clicks INT NOT NULL DEFAULT 0,
    orders INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_distribution_asset FOREIGN KEY (asset_id) REFERENCES ecosystem_content_assets(id),
    UNIQUE KEY uk_distribution_code (distribution_code),
    KEY idx_distribution_asset (asset_id)
);

CREATE TABLE IF NOT EXISTS ecosystem_settlements (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    distribution_id BIGINT NOT NULL,
    gross_amount DECIMAL(12,2) NOT NULL,
    creator_amount DECIMAL(12,2) NOT NULL,
    platform_points DECIMAL(12,2) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'READY',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_settlement_distribution FOREIGN KEY (distribution_id) REFERENCES mcn_distribution_links(id),
    KEY idx_settlement_distribution (distribution_id)
);

INSERT INTO users (id, name, role)
VALUES (1, '演示学员', 'LEARNER')
ON DUPLICATE KEY UPDATE name = VALUES(name);

INSERT INTO training_scenarios
    (id, name, job_role, objective, avatar_name, rubric_json)
VALUES
    (1, '顾客投诉处理', '零售导购/客服',
     '识别顾客核心诉求，完成解释、安抚和解决方案推荐',
     '小安',
     JSON_OBJECT(
         'version', 'v1',
         'dimensions', JSON_ARRAY(
             'requirement_understanding',
             'communication',
             'service_attitude',
             'conversion_ability'
         )
     ))
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    objective = VALUES(objective),
    rubric_json = VALUES(rubric_json);

INSERT INTO training_scenarios
    (id, name, job_role, objective, avatar_name, rubric_json)
VALUES
    (2, '销售需求挖掘', '零售导购',
     '通过提问识别客户预算、偏好和使用场景，完成有依据的商品推荐',
     '小宁',
     JSON_OBJECT(
         'version', 'v1',
         'dimensions', JSON_ARRAY(
             'requirement_understanding',
             'communication',
             'service_attitude',
             'conversion_ability'
         )
     )),
    (3, '售后换货沟通', '售后客服',
     '准确确认换货条件，安抚客户情绪并推动问题闭环',
     '小满',
     JSON_OBJECT(
         'version', 'v1',
         'dimensions', JSON_ARRAY(
             'requirement_understanding',
             'communication',
             'service_attitude',
             'conversion_ability'
         )
     )),
    (4, '高价值客户接待', '门店店长',
     '识别高价值客户诉求，提供有温度的接待和个性化方案',
     '小禾',
     JSON_OBJECT(
         'version', 'v1',
         'dimensions', JSON_ARRAY(
             'requirement_understanding',
         'communication',
         'service_attitude',
         'conversion_ability'
         )
     )),
    (5, '幼儿陪伴聊天', '幼儿陪伴教练',
     '用简单、温和的短句和幼儿聊天，通过提问与回应了解兴趣和情绪，在需要时安全、友好地结束对话',
     '小芽',
     JSON_OBJECT(
         'version', 'v1',
         'dimensions', JSON_ARRAY(
             'requirement_understanding',
             'communication',
             'service_attitude',
             'conversion_ability'
         )
     ))
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    job_role = VALUES(job_role),
    objective = VALUES(objective),
    avatar_name = VALUES(avatar_name),
    rubric_json = VALUES(rubric_json);
