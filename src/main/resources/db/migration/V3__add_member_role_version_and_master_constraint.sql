-- 로그인 시에도 증가하는 version과 권한 변경 순서를 분리한다.
-- 일반 회원·운영진은 NULL을 공유하고, MASTER만 유일 키 1을 점유한다.
ALTER TABLE members
    ADD COLUMN role_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN master_slot TINYINT GENERATED ALWAYS AS
        (CASE WHEN role = 'MASTER' THEN 1 ELSE NULL END) VIRTUAL,
    ADD CONSTRAINT ck_members_role_version CHECK (role_version >= 0),
    ADD UNIQUE KEY uk_members_master_slot (master_slot);
