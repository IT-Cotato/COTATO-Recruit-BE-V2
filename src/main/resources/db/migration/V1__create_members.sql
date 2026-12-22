CREATE TABLE members (
    id BIGINT NOT NULL AUTO_INCREMENT,
    google_sub VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    email VARCHAR(320) NOT NULL,
    display_name VARCHAR(255) NULL,
    role VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'MEMBER',
    status VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'ACTIVE',
    version BIGINT NOT NULL DEFAULT 0,
    last_login_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_members_google_sub (google_sub),
    KEY ix_members_created (created_at DESC, id DESC),
    KEY ix_members_role_created (role, created_at DESC, id DESC),
    CONSTRAINT ck_members_role CHECK (role IN ('MEMBER', 'ADMIN', 'MASTER')),
    CONSTRAINT ck_members_status CHECK (status IN ('ACTIVE', 'BLOCKED')),
    CONSTRAINT ck_members_version CHECK (version >= 0)
) ENGINE = InnoDB DEFAULT CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
