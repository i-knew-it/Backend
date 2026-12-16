-- =====================================================================
-- V24: 주간 순위 확정 표식 (PR #92 리뷰)
--  - V23은 group_weekly_rankings에 행이 있는지로 확정 여부를 봤다. 그러면 그룹이 하나도 없던 주는 확정해도 표식이 없고,
--    확정 뒤 그 주의 그룹이 모두 지워지면(CASCADE) 표식도 사라져 다시 확정 전(finalized:false)으로 보인다
--  - 주마다 한 행을 결과·피드와 같은 트랜잭션에서 먼저 넣는다. 그룹을 참조하지 않아 그룹이 지워져도 남는다
--  - INSERT ... ON CONFLICT DO NOTHING이 0행이면 이미 확정됐거나 다른 실행이 확정 중이다(그 커밋을 기다린 뒤 0행)
-- =====================================================================

CREATE TABLE group_weekly_ranking_runs (
    week_start    date         PRIMARY KEY,
    group_count   int          NOT NULL,
    finalized_at  timestamptz  NOT NULL DEFAULT now()
);

COMMENT ON TABLE  group_weekly_ranking_runs IS '주간 그룹 순위를 확정한 주 (주마다 한 행, 그룹 삭제와 무관하게 남는다)';
COMMENT ON COLUMN group_weekly_ranking_runs.group_count IS '확정할 때 저장한 그룹 수 (순위에서 빠진 그룹 포함)';

-- V23 이후 이미 저장된 주(로컬 등)는 확정한 것으로 옮긴다
INSERT INTO group_weekly_ranking_runs (week_start, group_count)
SELECT week_start, count(*) FROM group_weekly_rankings GROUP BY week_start;
