-- V16：计划步骤允许模型选择花园装饰/建造提案（L3 创作能力）。
-- 旧 CHECK 只允许 TRAVEL/ACTIVITY/WAIT，会让 DECORATE/PROPOSE_BUILDING 步骤在写入时失败。
ALTER TABLE pet_plan_step DROP CHECK ck_step_type;
ALTER TABLE pet_plan_step ADD CONSTRAINT ck_step_type
    CHECK (type IN ('TRAVEL', 'ACTIVITY', 'WAIT', 'DECORATE', 'PROPOSE_BUILDING'));
