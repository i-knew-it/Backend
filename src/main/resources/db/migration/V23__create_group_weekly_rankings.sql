-- =====================================================================
-- V23: 스터디 그룹 간 주간 순위 (커뮤니티 4단계)
--  - 한 주는 월요일 00:00 ~ 일요일 24:00 (한국 시간). 순위 기준은 주간 참여율
--    = 학습한 칸 / 전체 칸. 멤버마다 (가입한 날과 주 시작 중 늦은 날) ~ 기준일의 날 수가 칸이다
--  - 이번 주 순위는 저장하지 않고 조회할 때 계산한다. 지난주 순위는 매일 01:00 스케줄러가 아직 없으면 확정해 이 테이블에 저장한다
--  - 순위에 든 그룹(RANKED)만 rank가 있고, 멤버 3명 미만(NOT_ENOUGH_MEMBERS)·순위 참여를 끈 그룹(RANKING_DISABLED)도
--    "내 그룹이 왜 빠졌는지"를 보여 주려고 함께 저장한다
--  - users를 참조하지 않는다(완전 삭제 목록에 넣지 않음). 그룹이 지워지면 CASCADE
--  - 10위 안에 든 그룹에는 피드 소식(WEEKLY_RANK)을 남긴다: group_feed_items에 종류와 rank 컬럼을 추가한다
-- =====================================================================

CREATE TABLE group_weekly_rankings (
    week_start     date         NOT NULL,
    group_id       char(26)     NOT NULL REFERENCES study_groups (id) ON DELETE CASCADE,
    status         varchar(30)  NOT NULL CHECK (status IN ('RANKED', 'NOT_ENOUGH_MEMBERS', 'RANKING_DISABLED')),
    rank           int,
    member_count   int          NOT NULL,
    learned_slots  int          NOT NULL,
    total_slots    int          NOT NULL,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (week_start, group_id),
    CONSTRAINT ck_group_weekly_rankings_rank CHECK ((status = 'RANKED') = (rank IS NOT NULL))
);

CREATE INDEX idx_group_weekly_rankings_rank ON group_weekly_rankings (week_start, rank) WHERE rank IS NOT NULL;

COMMENT ON TABLE  group_weekly_rankings IS '지난주 그룹 순위 확정 결과 (주 단위, 이번 주는 저장하지 않고 계산)';
COMMENT ON COLUMN group_weekly_rankings.week_start IS '그 주의 월요일 (한국 시간)';
COMMENT ON COLUMN group_weekly_rankings.rank IS '순위 (참여율이 같으면 공동 순위). 순위에 들지 않은 그룹은 NULL';
COMMENT ON COLUMN group_weekly_rankings.learned_slots IS '멤버들이 학습한 날의 합';
COMMENT ON COLUMN group_weekly_rankings.total_slots IS '멤버마다 가입한 날(또는 주 시작)부터 주 끝까지의 날 수 합';

-- 피드: 지난주 순위 소식
ALTER TABLE group_feed_items DROP CONSTRAINT group_feed_items_type_check;
ALTER TABLE group_feed_items ADD CONSTRAINT group_feed_items_type_check
    CHECK (type IN ('LEARNED', 'STREAK_MILESTONE', 'GROUP_STREAK_MILESTONE', 'WEEKLY_RANK'));
ALTER TABLE group_feed_items ADD COLUMN rank int;
COMMENT ON COLUMN group_feed_items.rank IS '지난주 순위 소식의 순위';
CREATE UNIQUE INDEX uq_group_feed_weekly_rank ON group_feed_items (group_id, feed_date)
    WHERE type = 'WEEKLY_RANK';
