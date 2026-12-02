-- AI 피드백 분석 요청 시각. PENDING이 "언제부터" 이어졌는지 알아야, 서버 재시작 등으로 분석이 끊겨
-- PENDING에 갇힌 답변을 찾아낼 수 있다. 제출할 때와 재시도를 선점할 때마다 갱신한다.
ALTER TABLE answers
    ADD COLUMN feedback_requested_at timestamptz NOT NULL DEFAULT now();

-- 오래된 PENDING을 주기적으로 찾는 조회용. PENDING인 행만 담아 작게 유지된다
CREATE INDEX idx_answers_feedback_pending
    ON answers (feedback_requested_at)
    WHERE feedback_status = 'PENDING' AND deleted_at IS NULL;

COMMENT ON COLUMN answers.feedback_requested_at IS 'AI 피드백 분석을 마지막으로 요청한 시각 (제출 또는 재시도 시 갱신). PENDING이 오래 이어지면 FAILED로 되돌린다';
