CREATE TABLE member_role_histories (
    id BIGINT NOT NULL AUTO_INCREMENT,
    target_member_id BIGINT NOT NULL,
    actor_type VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_member_id BIGINT NULL,
    previous_role VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    new_role VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    change_type VARCHAR(30) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    role_version BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    initial_master_slot TINYINT GENERATED ALWAYS AS
        (CASE WHEN change_type = 'INITIAL_MASTER' THEN 1 ELSE NULL END) VIRTUAL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_history_target_version (target_member_id, role_version),
    UNIQUE KEY uk_role_history_initial_master (initial_master_slot),
    KEY ix_role_history_created (created_at DESC, id DESC),
    KEY ix_role_history_target_created (target_member_id, created_at DESC, id DESC),
    KEY ix_role_history_actor (actor_member_id),
    CONSTRAINT fk_role_history_target FOREIGN KEY (target_member_id) REFERENCES members (id),
    CONSTRAINT fk_role_history_actor FOREIGN KEY (actor_member_id) REFERENCES members (id),
    CONSTRAINT ck_role_history_version CHECK (role_version > 0),
    CONSTRAINT ck_role_history_transition CHECK (
        (change_type = 'INITIAL_MASTER' AND actor_type = 'SYSTEM' AND actor_member_id IS NULL
            AND previous_role = 'MEMBER' AND new_role = 'MASTER')
        OR
        (actor_type = 'MEMBER' AND actor_member_id IS NOT NULL AND actor_member_id <> target_member_id
            AND ((change_type = 'GRANT_ADMIN' AND previous_role = 'MEMBER' AND new_role = 'ADMIN')
              OR (change_type = 'REVOKE_ADMIN' AND previous_role = 'ADMIN' AND new_role = 'MEMBER')))
    )
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
