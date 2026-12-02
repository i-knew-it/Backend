-- AI 피드백 생성 상태. 학습 진행 상태(answers.status)와 분리해서 관리한다.
-- PENDING: 분석 대기·진행 중 / COMPLETED: 피드백 생성 완료 / FAILED: AI 분석 실패 (답변은 보존, 재시도 가능)
CREATE TYPE feedback_status AS ENUM ('PENDING', 'COMPLETED', 'FAILED');

ALTER TABLE answers
    ADD COLUMN feedback_status feedback_status NOT NULL DEFAULT 'PENDING';

COMMENT ON COLUMN answers.feedback_status IS 'AI 피드백 생성 상태 (PENDING / COMPLETED / FAILED)';
