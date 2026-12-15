-- =====================================================================
-- V19: 스터디 그룹 (커뮤니티 1단계: 그룹 기본)
--  - 결정(2026-12-15): 그룹은 분야를 고르지 않는다. 공개 그룹은 목록에서 바로 가입, 비공개 그룹은 초대 코드로 가입
--  - 방장은 group_members.role = 'OWNER'로 표시한다(그룹당 1명, 부분 유니크 인덱스). study_groups가 users를
--    직접 참조하지 않아 회원 완전 삭제는 group_members만 지우면 되고, 방장 넘기기는 별도로 처리한다
--  - 그룹을 지우면 멤버 행은 함께 지운다(ON DELETE CASCADE)
-- =====================================================================

CREATE TABLE study_groups (
    id               char(26)     PRIMARY KEY,
    name             varchar(30)  NOT NULL,
    description      varchar(200),
    visibility       varchar(10)  NOT NULL CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    invite_code      char(8)      NOT NULL,
    max_members      int          NOT NULL CHECK (max_members BETWEEN 2 AND 50),
    notice           varchar(100),
    ranking_enabled  boolean      NOT NULL DEFAULT true,
    created_at       timestamptz  NOT NULL,
    updated_at       timestamptz  NOT NULL,
    CONSTRAINT uq_study_groups_invite_code UNIQUE (invite_code)
);

-- 공개 그룹 목록(최신순 키셋)
CREATE INDEX idx_study_groups_public ON study_groups (id DESC) WHERE visibility = 'PUBLIC';

COMMENT ON TABLE  study_groups IS '스터디 그룹';
COMMENT ON COLUMN study_groups.visibility IS 'PUBLIC: 목록에 보이고 바로 가입 / PRIVATE: 초대 코드로만 가입';
COMMENT ON COLUMN study_groups.invite_code IS '초대 코드 8자리 (헷갈리는 글자 제외, 방장이 재발급하면 이전 코드는 무효)';
COMMENT ON COLUMN study_groups.max_members IS '정원 (2~50)';
COMMENT ON COLUMN study_groups.notice IS '방장 공지 한 줄';
COMMENT ON COLUMN study_groups.ranking_enabled IS '그룹 간 순위 참여 여부';

CREATE TABLE group_members (
    id          char(26)     PRIMARY KEY,
    group_id    char(26)     NOT NULL REFERENCES study_groups (id) ON DELETE CASCADE,
    user_id     char(26)     NOT NULL REFERENCES users (id),
    role        varchar(10)  NOT NULL CHECK (role IN ('OWNER', 'MEMBER')),
    created_at  timestamptz  NOT NULL,
    CONSTRAINT uq_group_members_group_user UNIQUE (group_id, user_id)
);

CREATE INDEX idx_group_members_user ON group_members (user_id);
-- 그룹당 방장 1명
CREATE UNIQUE INDEX uq_group_members_owner ON group_members (group_id) WHERE role = 'OWNER';

COMMENT ON TABLE  group_members IS '스터디 그룹 멤버 (그룹+사용자 유일)';
COMMENT ON COLUMN group_members.role IS 'OWNER(방장, 그룹당 1명) / MEMBER';
COMMENT ON COLUMN group_members.created_at IS '가입 시각 (방장 넘기기 순서의 기준)';
