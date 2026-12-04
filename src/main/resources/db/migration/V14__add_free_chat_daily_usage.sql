-- 자유 채팅의 일일 사용 횟수. AI 호출이 비용이 드는데 자유 채팅은 사용자당 대화가 하나로 이어져서 답변 채팅처럼
-- 구조적인 상한이 없으므로, 사용자·날짜(사용자 타임존 기준)별로 요청 횟수를 세어 한도를 넘기면 AI를 부르기 전에 거절한다.
-- 사용량 로그(ai_usage_logs)는 호출이 끝난 뒤에 쌓여서 한도로 쓸 수 없고, 실패하거나 버려진 호출도 토큰을 쓸 수 있으므로
-- 호출 전에 횟수를 예약하는 이 카운터를 따로 둔다. 한 번의 INSERT ... ON CONFLICT로 올려서 동시 요청도 한도를 넘기지 못한다.
CREATE TABLE free_chat_daily_usage (
    user_id        char(26)  NOT NULL REFERENCES users (id),
    usage_date     date      NOT NULL,
    request_count  integer   NOT NULL DEFAULT 0 CHECK (request_count >= 0),
    PRIMARY KEY (user_id, usage_date)
);

COMMENT ON TABLE  free_chat_daily_usage IS '자유 채팅 일일 사용 횟수 (사용자·날짜별, AI 호출 전에 예약)';
COMMENT ON COLUMN free_chat_daily_usage.usage_date IS '사용자 타임존 기준 날짜';
COMMENT ON COLUMN free_chat_daily_usage.request_count IS '그날 AI 호출을 위해 예약한 횟수 (AI를 부르기 전에 거절된 요청은 되돌린다)';
