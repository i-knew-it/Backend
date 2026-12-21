-- AI 피드백 분석의 시도 번호. 분석 요청(최초 제출, 재시도, 답변 수정)마다 1씩 올라가고, 분석은 결과를 기록할 때
-- "내 시도 번호가 아직 현재 번호인지" 확인해서 밀려난 오래된 분석이 새 답변·새 시도의 상태를 덮어쓰지 못하게 한다.
-- 지금까지는 feedback_retry_count가 재시도 한도와 시도 번호를 겸했는데, 답변을 수정해도 재시도 횟수는 쓰지 않으므로 둘을 분리한다.
ALTER TABLE answers
    ADD COLUMN feedback_attempt integer NOT NULL DEFAULT 0;

-- 기존 답변은 시도 번호가 재시도 횟수와 같았다(수정 기능이 없었으므로). 진행 중인 분석이 있어도 번호가 어긋나지 않는다
UPDATE answers SET feedback_attempt = feedback_retry_count;

ALTER TABLE answers
    ADD CONSTRAINT ck_answers_feedback_attempt CHECK (feedback_attempt >= 0);

COMMENT ON COLUMN answers.feedback_attempt IS 'AI 피드백 분석 시도 번호 (최초 제출 0, 재시도·답변 수정마다 1 증가). 분석 결과는 현재 번호와 같은 시도만 기록할 수 있다';
COMMENT ON COLUMN answers.feedback_retry_count IS 'AI 피드백 재시도 횟수 (FAILED → PENDING으로 되돌릴 때마다 1 증가). 재시도 한도 계산에만 쓰고 답변 수정은 세지 않는다';
