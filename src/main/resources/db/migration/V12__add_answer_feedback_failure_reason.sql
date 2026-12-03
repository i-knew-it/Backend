-- AI 피드백이 FAILED가 된 원인. 프론트에 원인에 맞는 안내 문구를 내려주기 위한 값이고, FAILED일 때만 의미가 있다.
-- AI_UNAVAILABLE: AI 호출 실패(통신·시간 초과·인증 등) / AI_RESPONSE_INVALID: AI 응답을 쓸 수 없음(형식 오류)
-- ANALYSIS_INTERRUPTED: 분석이 끊겨 오래 PENDING에 갇혀 복구됨 / INTERNAL_ERROR: 서버 내부의 예상 밖 오류
-- 이 컬럼이 생기기 전에 FAILED가 된 답변은 null이고, 조회 시 일반 문구로 보여 준다.
-- 재시도·답변 수정으로 PENDING으로 돌아가면 null로 비운다.
-- feedback_status 등 다른 상태 컬럼과 같이 PostgreSQL 네이티브 enum으로 둔다.
CREATE TYPE feedback_failure_reason AS ENUM
    ('AI_UNAVAILABLE', 'AI_RESPONSE_INVALID', 'ANALYSIS_INTERRUPTED', 'INTERNAL_ERROR');

ALTER TABLE answers
    ADD COLUMN feedback_failure_reason feedback_failure_reason;

COMMENT ON COLUMN answers.feedback_failure_reason IS 'AI 피드백 실패 원인 (feedback_status가 FAILED일 때만 값이 있고, 재시도·답변 수정 시 비운다. 이전에 실패한 답변은 null)';
