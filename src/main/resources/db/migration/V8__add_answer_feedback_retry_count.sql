-- AI 피드백 재시도 횟수. 재시도 1회마다 AI 호출 비용이 들기 때문에 답변당 횟수를 제한한다(앱에서 3회)
ALTER TABLE answers
    ADD COLUMN feedback_retry_count integer NOT NULL DEFAULT 0;

ALTER TABLE answers
    ADD CONSTRAINT ck_answers_feedback_retry_count CHECK (feedback_retry_count >= 0);

COMMENT ON COLUMN answers.feedback_retry_count IS 'AI 피드백 재시도 횟수 (FAILED → PENDING으로 되돌릴 때마다 1 증가)';
