-- =====================================================================
-- V22: 스터디 그룹 활동 피드·응원 리액션 (커뮤니티 3단계)
--  - 피드는 사람이 쓰지 않고 서버가 만든다: 학습 완료(LEARNED), 개인 스트릭 달성(STREAK_MILESTONE),
--    그룹 스트릭 달성(GROUP_STREAK_MILESTONE). 그룹 스트릭 소식은 만든 사람이 없어 user_id가 NULL이다
--  - 그룹 스트릭 소식은 그룹·날짜(한국 시간)당 한 번(부분 유니크 인덱스, INSERT ... ON CONFLICT DO NOTHING)
--  - 피드는 30일 뒤 자동 삭제한다(GroupFeedCleanupScheduler). 리액션은 피드와 함께 지워진다(ON DELETE CASCADE)
--  - 회원 완전 삭제: 내가 만든 소식(user_id)과 내 리액션(user_id)을 지운다(AccountPurgeService)
-- =====================================================================

CREATE TABLE group_feed_items (
    id           char(26)     PRIMARY KEY,
    group_id     char(26)     NOT NULL REFERENCES study_groups (id) ON DELETE CASCADE,
    user_id      char(26)     REFERENCES users (id),
    type         varchar(30)  NOT NULL CHECK (type IN ('LEARNED', 'STREAK_MILESTONE', 'GROUP_STREAK_MILESTONE')),
    concept_tag  varchar(50),
    streak       int,
    feed_date    date         NOT NULL,
    created_at   timestamptz  NOT NULL DEFAULT now()
);

-- 그룹 피드 최신순 키셋
CREATE INDEX idx_group_feed_items_group ON group_feed_items (group_id, id DESC);
CREATE INDEX idx_group_feed_items_user ON group_feed_items (user_id);
-- 30일 지난 피드 정리
CREATE INDEX idx_group_feed_items_created ON group_feed_items (created_at);
CREATE UNIQUE INDEX uq_group_feed_group_streak_daily ON group_feed_items (group_id, feed_date)
    WHERE type = 'GROUP_STREAK_MILESTONE';

COMMENT ON TABLE  group_feed_items IS '스터디 그룹 활동 피드 (서버가 만드는 소식, 30일 보관)';
COMMENT ON COLUMN group_feed_items.user_id IS '소식의 주인공 (그룹 스트릭 소식은 NULL)';
COMMENT ON COLUMN group_feed_items.concept_tag IS '학습 완료 소식의 분야 (답변 내용·정답 여부는 싣지 않는다)';
COMMENT ON COLUMN group_feed_items.streak IS '스트릭 달성 소식의 일수';
COMMENT ON COLUMN group_feed_items.feed_date IS '소식이 생긴 날 (한국 시간)';

CREATE TABLE group_feed_reactions (
    feed_item_id  char(26)     NOT NULL REFERENCES group_feed_items (id) ON DELETE CASCADE,
    user_id       char(26)     NOT NULL REFERENCES users (id),
    emoji         varchar(10)  NOT NULL CHECK (emoji IN ('CLAP', 'FIRE', 'MUSCLE')),
    created_at    timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (feed_item_id, user_id, emoji)
);

CREATE INDEX idx_group_feed_reactions_user ON group_feed_reactions (user_id);

COMMENT ON TABLE  group_feed_reactions IS '피드 응원 리액션 (👏 CLAP, 🔥 FIRE, 💪 MUSCLE, 종류마다 켜고 끔)';
