-- =====================================================================
-- V17: 스터디 카드를 "학습을 완료한 오늘의 질문" 단위로 바꾼다
--  - 결정(2026-12-12): 맞든 틀리든 학습을 완료한 오늘의 질문은 모두 카드가 된다. 자유 채팅은 포함하지 않는다
--  - 카드는 사용자 + 질문당 1장(UNIQUE(user_id, question_id)). 같은 질문을 다시 풀면 같은 카드를 최신 답변으로 갱신한다
--  - 앞면·뒷면 문구는 저장하지 않는다. 질문·채점 기준·그 답변의 피드백으로 조회할 때 조합한다(AI 호출 없음)
--  - 이전 스키마의 카드(분야 태그당 1장)는 만드는 코드가 없어 행이 없다. 새 NOT NULL 컬럼을 넣기 전에 혹시 남은 행을 비운다
-- =====================================================================

DELETE FROM study_cards;

ALTER TABLE study_cards DROP CONSTRAINT uq_study_cards_user_tag;
ALTER TABLE study_cards DROP COLUMN front;
ALTER TABLE study_cards DROP COLUMN back;

ALTER TABLE study_cards ADD COLUMN question_id char(26) NOT NULL REFERENCES questions (id);
ALTER TABLE study_cards ADD COLUMN answer_id char(26) NOT NULL REFERENCES answers (id);
ALTER TABLE study_cards ADD COLUMN last_studied_at timestamptz NOT NULL;

ALTER TABLE study_cards ADD CONSTRAINT uq_study_cards_user_question UNIQUE (user_id, question_id);

COMMENT ON TABLE  study_cards IS '스터디 카드 (학습을 완료한 오늘의 질문당 1장, 사용자+질문 유일)';
COMMENT ON COLUMN study_cards.concept_tag IS '질문의 분야 태그 (필터용으로 복사)';
COMMENT ON COLUMN study_cards.question_id IS '카드의 질문';
COMMENT ON COLUMN study_cards.answer_id IS '가장 최근에 학습을 완료한 답변 (뒷면의 피드백·노트 이동에 사용)';
COMMENT ON COLUMN study_cards.last_studied_at IS '가장 최근에 이 질문의 학습을 완료한 시각';
COMMENT ON COLUMN study_cards.last_error_at IS '최근 답변에 빠뜨림·오류가 있었으면 그 학습 완료 시각, 다 맞았으면 null';
