-- =====================================================================
-- V16: 이메일 확인 코드(6자리)와 회원 탈퇴 유예
--  - email_codes: 메일로 보내는 6자리 확인 코드. (email, purpose)당 1행이고 다시 보내면 같은 행을 새 코드로 바꾼다.
--    코드는 해시만 저장한다. 재발송 간격·시간당 발송 횟수·틀린 횟수를 이 행에서 센다(서버를 재시작해도 유지)
--  - users.deleted_at: 탈퇴 유예(30일) 중인 계정과 완전 삭제 대상을 찾는 부분 인덱스
-- =====================================================================

CREATE TYPE email_code_purpose AS ENUM ('SIGNUP', 'ACCOUNT_DELETE', 'ACCOUNT_RESTORE');

CREATE TABLE email_codes (
    id                 char(26)            PRIMARY KEY,
    email              varchar(255)        NOT NULL,
    purpose            email_code_purpose  NOT NULL,
    code_hash          char(64)            NOT NULL,
    expires_at         timestamptz         NOT NULL,
    failed_attempts    int                 NOT NULL DEFAULT 0,
    last_sent_at       timestamptz         NOT NULL,
    window_started_at  timestamptz         NOT NULL,
    sent_count         int                 NOT NULL DEFAULT 1,
    created_at         timestamptz         NOT NULL DEFAULT now(),
    CONSTRAINT uq_email_codes_email_purpose UNIQUE (email, purpose)
);

CREATE INDEX idx_email_codes_window ON email_codes (window_started_at);

COMMENT ON TABLE  email_codes IS '메일 확인 코드 (6자리, 해시 저장, (email, purpose)당 1행)';
COMMENT ON COLUMN email_codes.purpose IS 'SIGNUP(가입 인증) / ACCOUNT_DELETE(탈퇴 확인) / ACCOUNT_RESTORE(탈퇴 유예 계정 복구)';
COMMENT ON COLUMN email_codes.code_hash IS 'SHA-256(목적:이메일:코드)';
COMMENT ON COLUMN email_codes.failed_attempts IS '현재 코드로 틀린 횟수 (한도를 넘으면 그 코드는 무효)';
COMMENT ON COLUMN email_codes.window_started_at IS '시간당 발송 횟수를 세는 고정 윈도우의 시작 시각';

CREATE INDEX idx_users_deleted_at ON users (deleted_at) WHERE deleted_at IS NOT NULL;
