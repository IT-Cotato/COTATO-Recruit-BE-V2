-- 운영자 전용 일회성 DDL. Flyway 및 애플리케이션 기동 경로에 포함하지 않는다.
-- 원본은 승인 전 안전한 별도 백업에도 보관한다. 각 값의 증빙은 비식별 참조 번호로만 남긴다.
CREATE TABLE ops_member_time_v1 (
    batch_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    field_name VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    record_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    expected_version BIGINT NOT NULL,
    expected_role_version BIGINT NOT NULL,
    original_at DATETIME(6) NOT NULL,
    corrected_at DATETIME(6) GENERATED ALWAYS AS (original_at + INTERVAL 9 HOUR) STORED,
    evidence_ref VARCHAR(96) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    approved_at DATETIME(6) NULL,
    applied_at DATETIME(6) NULL,
    reverted_at DATETIME(6) NULL,
    -- 작업 번호를 바꿔도 같은 컬럼은 두 번 등록할 수 없다. 원복 후에도 기록을 유지한다.
    PRIMARY KEY (field_name, record_id),
    KEY ix_member_time_batch (batch_ref, member_id, field_name, record_id),
    CHECK (CHAR_LENGTH(TRIM(batch_ref)) > 0 AND CHAR_LENGTH(TRIM(evidence_ref)) > 0),
    CHECK (record_id > 0 AND member_id > 0 AND expected_version >= 0 AND expected_role_version >= 0),
    CHECK ((field_name IN ('members.created_at', 'members.last_login_at', 'members.updated_at')
                AND record_id = member_id)
        OR (field_name = 'member_role_histories.created_at' AND expected_role_version > 0)),
    CHECK (corrected_at IS NOT NULL AND corrected_at > original_at),
    CHECK (applied_at IS NULL OR approved_at IS NOT NULL),
    CHECK (reverted_at IS NULL OR applied_at IS NOT NULL)
) ENGINE = InnoDB;
