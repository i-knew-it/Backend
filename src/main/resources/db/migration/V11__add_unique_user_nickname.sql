-- 닉네임을 활성 계정 안에서 유일하게 만든다(대소문자 구분 없음: "Kim"과 "kim"은 같은 닉네임).
-- 탈퇴(soft delete)한 계정의 닉네임은 다시 쓸 수 있도록 이메일 인덱스처럼 부분 유니크 인덱스를 쓴다.

-- 기존 데이터에 같은 닉네임이 있으면 인덱스를 만들 수 없으므로 먼저 정리한다.
-- 가장 먼저 가입한 계정은 그대로 두고, 나머지는 닉네임 뒤에 4자리 숫자를 붙인다(20자 제한 안에서, 겹치지 않을 때까지 다시 뽑는다)
DO $$
DECLARE
    dup RECORD;
    candidate text;
    attempts integer;
BEGIN
    FOR dup IN
        SELECT id, nickname
        FROM (
            SELECT id, nickname,
                   row_number() OVER (PARTITION BY lower(nickname) ORDER BY created_at, id) AS rn
            FROM users
            WHERE deleted_at IS NULL
        ) ranked
        WHERE rn > 1
    LOOP
        attempts := 0;
        LOOP
            attempts := attempts + 1;
            -- 같은 접두어의 숫자 9000가지가 거의 다 차야 닿는 한도다. 닿으면 멈추지 않고 원인을 알려 주며 실패시킨다
            IF attempts > 100 THEN
                RAISE EXCEPTION '중복 닉네임을 정리하지 못했습니다(100번 시도 후에도 겹침): user_id=%, nickname=%',
                    dup.id, dup.nickname;
            END IF;
            candidate := left(dup.nickname, 16) || (floor(random() * 9000) + 1000)::int;
            EXIT WHEN NOT EXISTS (
                SELECT 1 FROM users WHERE deleted_at IS NULL AND lower(nickname) = lower(candidate)
            );
        END LOOP;
        UPDATE users SET nickname = candidate WHERE id = dup.id;
    END LOOP;
END $$;

CREATE UNIQUE INDEX uq_users_nickname_active
    ON users (lower(nickname)) WHERE deleted_at IS NULL;

COMMENT ON COLUMN users.nickname IS '닉네임 (화면에서 사용자를 부르는 이름). 활성 계정 안에서 대소문자 구분 없이 유일';
