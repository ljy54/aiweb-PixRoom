-- 小鲸活跃度：只影响规划节奏（在线最小间隔、离线间隔、每日规划上限），不影响行为风格。
-- 默认 NORMAL 与既有默认完全一致（120s / 45min / 40 次），老用户升级后无感。
ALTER TABLE pet_life_runtime
    ADD COLUMN activity_level VARCHAR(16) NOT NULL DEFAULT 'NORMAL' AFTER background_window_hours,
    ADD CONSTRAINT ck_life_runtime_activity
        CHECK (activity_level IN ('QUIET', 'NORMAL', 'LIVELY'));
