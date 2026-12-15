-- =====================================================================
-- V21: 그룹을 지워도 콕 찌르기 기록(하루 한 번 제한)을 남긴다 (PR #90 리뷰)
--  - V20은 group_id가 ON DELETE CASCADE라, 방장이 그룹을 지우면 그날의 찌르기 기록도 지워졌다. 그러면 같은 두 사람이
--    함께 있는 다른 그룹에서 같은 날 다시 찌를 수 있었다(같은 사람은 그룹이 달라도 하루 한 번이라는 규칙이 깨짐)
--  - group_id는 "어느 그룹에서 찔렀는지" 기록일 뿐이고, 제한 조회(user_id, target_user_id, poke_date)와 회원 완전 삭제는
--    group_id를 보지 않는다. 그룹이 지워지면 NULL로 둔다
-- =====================================================================

ALTER TABLE group_pokes ALTER COLUMN group_id DROP NOT NULL;
ALTER TABLE group_pokes DROP CONSTRAINT group_pokes_group_id_fkey;
ALTER TABLE group_pokes ADD CONSTRAINT group_pokes_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES study_groups (id) ON DELETE SET NULL;

COMMENT ON COLUMN group_pokes.group_id IS '찌른 그룹 (그룹이 지워지면 NULL, 하루 한 번 제한 기록은 남는다)';
