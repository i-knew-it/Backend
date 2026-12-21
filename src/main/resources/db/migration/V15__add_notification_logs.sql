-- ---------------------------------------------------------------------
-- notification_logs: 오늘의 질문 알림 발송 이력 (하루 1회 보장)
-- 발송 전에 이 행을 먼저 넣어서(INSERT ... ON CONFLICT DO NOTHING) 같은 사용자에게 같은 날 두 번 보내지 않는다.
-- ---------------------------------------------------------------------
CREATE TABLE notification_logs (
    id         char(26)     PRIMARY KEY,
    user_id    char(26)     NOT NULL REFERENCES users (id),
    sent_date  date         NOT NULL,
    sent_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_notification_logs_user_date UNIQUE (user_id, sent_date)
);

COMMENT ON TABLE  notification_logs IS '오늘의 질문 알림 발송 이력 (사용자당 하루 1건)';
COMMENT ON COLUMN notification_logs.sent_date IS '발송일 (사용자 타임존 기준 날짜)';
COMMENT ON COLUMN notification_logs.sent_at IS '발송을 선점한 시각';
