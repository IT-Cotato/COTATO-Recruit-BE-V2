-- MySQL 8.4. 전용 조회 연결에서 실행한다. 보정용 테이블이나 프로시저가 없어도 된다.
-- +9시간 후 미래가 되는 값은 조사 대상이다. 나머지도 자동으로 승인하지 않는다.
START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY;

SELECT UTC_TIMESTAMP(6) AS checked_at_utc,
       TIMESTAMPDIFF(SECOND, UTC_TIMESTAMP(), NOW()) AS session_offset_seconds,
       (SELECT COUNT(*) FROM members) AS members_total,
       (SELECT COUNT(*) FROM members WHERE role = 'MASTER') AS masters,
       (SELECT COUNT(*) FROM member_role_histories) AS histories_total,
       (SELECT COUNT(*) FROM member_role_histories WHERE change_type = 'INITIAL_MASTER') AS initial_masters,
       (SELECT COUNT(*) FROM members
        WHERE created_at > updated_at OR last_login_at < created_at OR last_login_at > updated_at)
        AS invalid_member_order;

SELECT field_name, COUNT(*) AS row_count, COUNT(stored_at) AS non_null_count,
       COUNT(CASE WHEN stored_at + INTERVAL 9 HOUR > UTC_TIMESTAMP(6) THEN 1 END) AS future_after_shift
FROM (
    SELECT 'members.created_at' AS field_name, created_at AS stored_at FROM members
    UNION ALL SELECT 'members.last_login_at', last_login_at FROM members
    UNION ALL SELECT 'members.updated_at', updated_at FROM members
    UNION ALL SELECT 'member_role_histories.created_at', created_at FROM member_role_histories
) AS cells
GROUP BY field_name ORDER BY field_name;

SELECT (SELECT COUNT(*) FROM information_schema.tables
        WHERE table_schema = DATABASE() AND table_name IN ('members', 'member_role_histories')
          AND engine = 'InnoDB') AS innodb_tables,
       (SELECT COUNT(*) FROM information_schema.columns
        WHERE table_schema = DATABASE() AND data_type = 'datetime' AND datetime_precision = 6
          AND ((table_name = 'members' AND column_name IN ('created_at', 'updated_at', 'last_login_at'))
            OR (table_name = 'member_role_histories' AND column_name = 'created_at'))) AS datetime6_columns,
       (SELECT COUNT(*) FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name IN ('members', 'member_role_histories')
          AND LOWER(extra) LIKE '%on update%') AS auto_updates,
       (SELECT COUNT(*) FROM information_schema.triggers
        WHERE trigger_schema = DATABASE() AND event_object_table IN ('members', 'member_role_histories'))
        AS visible_triggers;
ROLLBACK;
