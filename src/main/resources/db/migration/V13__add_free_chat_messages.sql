-- 자유 채팅 메시지. 피드백 화면이 아닌 곳(홈, 히스토리 등)에서 여는, 답변 맥락이 없는 AI 채팅의 대화다.
-- 사용자당 대화가 하나로 이어지고, 닫았다 다시 열어도 이전 대화가 남는다.
-- 답변에 붙은 채팅(chat_messages, answer_id NOT NULL)과 답변이 없는 자유 채팅을 섞지 않으려고 테이블을 따로 둔다
-- (학습 노트 입력은 chat_messages만 읽는다).
CREATE TABLE free_chat_messages (
    id          char(26)     PRIMARY KEY,
    user_id     char(26)     NOT NULL REFERENCES users (id),
    role        chat_role    NOT NULL,
    content     text         NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now()
);

-- ULID는 시간순 정렬 가능 → (user_id, id)로 대화 순서 조회
CREATE INDEX idx_free_chat_messages_user ON free_chat_messages (user_id, id);

COMMENT ON TABLE  free_chat_messages IS '자유 채팅 대화 (답변 맥락 없음, 사용자당 하나로 이어짐)';
COMMENT ON COLUMN free_chat_messages.role IS '발화자 (USER / ASSISTANT)';
