-- =====================================================================
-- V20: 스터디 그룹 콕 찌르기 (커뮤니티 2단계: 출석판·그룹 스트릭·콕 찌르기)
--  - 같은 사람을 하루(한국 시간 기준 날짜) 한 번만 찌를 수 있다. 그룹이 달라도 한 번이다(UNIQUE(user_id, target_user_id, poke_date))
--  - user_id는 찌른 사람이다. 회원 완전 삭제는 user_id로 지우고(AccountPurgeService), 찔린 사람 쪽은 ON DELETE CASCADE로 지워진다
--  - 출석판과 그룹 스트릭은 저장하지 않고 조회할 때 answers에서 계산한다
-- =====================================================================

CREATE TABLE group_pokes (
    id              char(26)     PRIMARY KEY,
    group_id        char(26)     NOT NULL REFERENCES study_groups (id) ON DELETE CASCADE,
    user_id         char(26)     NOT NULL REFERENCES users (id),
    target_user_id  char(26)     NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    poke_date       date         NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_group_pokes_daily UNIQUE (user_id, target_user_id, poke_date)
);

CREATE INDEX idx_group_pokes_target ON group_pokes (target_user_id);
CREATE INDEX idx_group_pokes_group ON group_pokes (group_id);

COMMENT ON TABLE  group_pokes IS '스터디 그룹 콕 찌르기 기록 (보낸 사람·받는 사람·날짜당 1건)';
COMMENT ON COLUMN group_pokes.user_id IS '찌른 사람';
COMMENT ON COLUMN group_pokes.target_user_id IS '찔린 사람';
COMMENT ON COLUMN group_pokes.poke_date IS '찌른 날 (한국 시간 기준)';
