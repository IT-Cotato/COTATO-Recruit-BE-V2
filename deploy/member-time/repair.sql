-- mysql 클라이언트로 별도 설치한다. 호출 계정의 권한만 사용한다.
DELIMITER $$
CREATE PROCEDURE ops_repair_member_time_v1(
    IN p_schema VARCHAR(64),
    IN p_batch VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin,
    IN p_action VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin,
    IN p_expected_cells INT
)
SQL SECURITY INVOKER
MODIFIES SQL DATA
BEGIN
    DECLARE finished, started, reverting BOOLEAN DEFAULT FALSE;
    DECLARE processed INT DEFAULT 0;
    DECLARE field_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin;
    DECLARE row_key, member_key, member_version, role_ver BIGINT;
    DECLARE original, corrected, approved, applied, reverted, old_value, new_value DATETIME(6);
    DECLARE plan CURSOR FOR
        SELECT field_name, record_id, member_id, expected_version, expected_role_version,
               original_at, corrected_at, approved_at, applied_at, reverted_at
        FROM ops_member_time_v1 WHERE batch_ref = p_batch
        ORDER BY member_id, field_name, record_id FOR UPDATE;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET finished = TRUE;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        IF started THEN ROLLBACK; END IF;
        RESIGNAL;
    END;

    IF p_schema IS NULL OR CAST(p_schema AS BINARY) <> CAST(DATABASE() AS BINARY)
       OR p_batch IS NULL OR CHAR_LENGTH(TRIM(p_batch)) = 0
       OR p_expected_cells IS NULL OR p_expected_cells < 1
       OR p_action IS NULL OR p_action NOT IN ('PREVIEW', 'APPLY', 'PREVIEW_REVERT', 'REVERT')
       OR @@session.autocommit <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invalid schema, batch, action, count or connection mode';
    END IF;

    -- 이미 열린 트랜잭션에서는 SET TRANSACTION이 실패한다. 호출자 트랜잭션을 암묵적으로 커밋하지 않는다.
    SET TRANSACTION ISOLATION LEVEL REPEATABLE READ;
    START TRANSACTION;
    SET started = TRUE;
    SET reverting = p_action IN ('PREVIEW_REVERT', 'REVERT');

    IF (SELECT COUNT(*) FROM information_schema.tables
        WHERE table_schema = DATABASE() AND engine = 'InnoDB'
          AND table_name IN ('members', 'member_role_histories', 'ops_member_time_v1')) <> 3
       OR (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = DATABASE() AND data_type = 'datetime' AND datetime_precision = 6
             AND ((table_name = 'members' AND column_name IN ('created_at', 'updated_at', 'last_login_at'))
               OR (table_name = 'member_role_histories' AND column_name = 'created_at'))) <> 4
       OR EXISTS (SELECT 1 FROM information_schema.triggers
                  WHERE trigger_schema = DATABASE()
                    AND event_object_table IN ('members', 'member_role_histories', 'ops_member_time_v1'))
       OR EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = DATABASE() AND table_name IN ('members', 'member_role_histories')
                    AND LOWER(extra) LIKE '%on update%') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected engine, date precision, trigger or automatic update';
    END IF;

    OPEN plan;
    apply_cells: LOOP
        FETCH plan INTO field_key, row_key, member_key, member_version, role_ver,
                        original, corrected, approved, applied, reverted;
        IF finished THEN LEAVE apply_cells; END IF;
        IF approved IS NULL OR approved > UTC_TIMESTAMP(6) OR reverted IS NOT NULL
           OR (applied IS NOT NULL) <> reverting
           OR corrected IS NULL OR corrected > UTC_TIMESTAMP(6) THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unapproved, stale, repeated or future correction';
        END IF;
        SET old_value = IF(reverting, corrected, original);
        SET new_value = IF(reverting, original, corrected);

        -- 실제 값, 대상 회원 및 버전이 모두 일치한 경우에만 원본 또는 보정값으로 교체한다.
        IF field_key = 'member_role_histories.created_at' THEN
            UPDATE member_role_histories h JOIN members m ON m.id = h.target_member_id
            SET h.created_at = new_value
            WHERE h.id = row_key AND h.target_member_id = member_key AND h.role_version = role_ver
              AND m.version = member_version AND h.created_at = old_value;
        ELSE
            UPDATE members
            SET created_at = IF(field_key = 'members.created_at', new_value, created_at),
                last_login_at = IF(field_key = 'members.last_login_at', new_value, last_login_at),
                updated_at = IF(field_key = 'members.updated_at', new_value, updated_at)
            WHERE id = row_key AND id = member_key AND version = member_version AND role_version = role_ver
              AND CASE field_key
                    WHEN 'members.created_at' THEN created_at
                    WHEN 'members.last_login_at' THEN last_login_at
                    WHEN 'members.updated_at' THEN updated_at
                  END = old_value;
        END IF;
        IF ROW_COUNT() <> 1 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Target missing or timestamp, owner or version changed';
        END IF;
        SET processed = processed + 1;
    END LOOP;
    CLOSE plan;

    IF processed <> p_expected_cells THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Approved cell count mismatch';
    END IF;
    -- 한 회원의 여러 값이 모두 바뀐 뒤 검사한다. 원복은 기존 원문 자체를 복원해야 한다.
    IF NOT reverting AND EXISTS (
        SELECT 1 FROM ops_member_time_v1 p JOIN members m ON m.id = p.member_id
        WHERE p.batch_ref = p_batch AND (m.created_at > m.updated_at OR m.created_at > m.last_login_at
            OR m.last_login_at > m.updated_at)
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Member chronology mismatch';
    END IF;

    UPDATE ops_member_time_v1
    SET applied_at = IF(reverting, applied_at, UTC_TIMESTAMP(6)),
        reverted_at = IF(reverting, UTC_TIMESTAMP(6), NULL)
    WHERE batch_ref = p_batch;
    IF ROW_COUNT() <> processed THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Ledger count mismatch';
    END IF;
    IF p_action IN ('PREVIEW', 'PREVIEW_REVERT') THEN
        ROLLBACK;
    ELSE
        COMMIT;
    END IF;
    SET started = FALSE;
    SELECT p_action AS action_taken, processed AS checked_cells;
END$$
DELIMITER ;
