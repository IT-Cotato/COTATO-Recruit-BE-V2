package com.cotato.recruit.domain.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.MountableFile;

class MemberTimeRepairTest {

    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");
    private static final String ORIGINAL = "2020-12-31 23:01:02.123456";
    private static final String CORRECTED = "2021-01-01 08:01:02.123456";
    private static JdbcTemplate jdbc;

    @BeforeAll
    static void install() throws Exception {
        MYSQL.start();
        var source = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Flyway.configure().dataSource(source).load().migrate();
        jdbc = new JdbcTemplate(source);
        script("inspect.sql"); // 도구 설치 전에도 독립 실행할 수 있어야 한다.
        script("ledger.sql");
        script("repair.sql");
    }

    @AfterAll
    static void stop() {
        MYSQL.stop();
    }

    private static String script(String name) throws Exception {
        MYSQL.copyFileToContainer(MountableFile.forHostPath("deploy/member-time/" + name), "/tmp/" + name);
        var result = MYSQL.execInContainer("sh", "-c", """
                MYSQL_PWD="$MYSQL_PASSWORD" mysql --batch --user="$MYSQL_USER" "$MYSQL_DATABASE" < "$1"
                """, "mysql-test", "/tmp/" + name);
        assertThat(result.getExitCode()).as("%s 설치 또는 실행", name).isZero();
        return result.getStdout();
    }

    @BeforeEach
    void seed() {
        jdbc.update("DELETE FROM ops_member_time_v1");
        jdbc.update("DELETE FROM member_role_histories");
        jdbc.update("DELETE FROM members");
        jdbc.update("""
                INSERT INTO members (id, google_sub, email, role, version, role_version,
                                     created_at, last_login_at, updated_at) VALUES
                (1, 'a', 'a@example.com', 'MASTER', 7, 1, ?, ?, ?),
                (2, 'b', 'b@example.com', 'MEMBER', 3, 0, ?, NULL, ?)
                """, ORIGINAL, ORIGINAL, ORIGINAL, CORRECTED, CORRECTED);
        jdbc.update("""
                INSERT INTO member_role_histories
                    (id, target_member_id, actor_type, previous_role, new_role, change_type, role_version, created_at)
                VALUES (11, 1, 'SYSTEM', 'MEMBER', 'MASTER', 'INITIAL_MASTER', 1, ?)
                """, ORIGINAL);
    }

    @Test
    void inspectionReturnsOnlyAggregatesAndDoesNotRequireAnApprovedPlan() throws Exception {
        var before = snapshot();
        assertThat(script("inspect.sql"))
                .contains("members.created_at\t2\t2\t0", "members.last_login_at\t2\t1\t0",
                        "members.updated_at\t2\t2\t0", "member_role_histories.created_at\t1\t1\t0")
                .doesNotContain("example.com", ORIGINAL, CORRECTED);
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void rehearsalApplyAndExactRecoveryKeepVersionsIdentityHistoryAndNulls() {
        plan();
        var before = snapshot();
        run("PREVIEW", 4);
        assertThat(snapshot()).isEqualTo(before);
        run("APPLY", 4);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM members m JOIN member_role_histories h ON h.target_member_id = m.id
                WHERE m.id = 1 AND m.role = 'MASTER' AND m.version = 7 AND m.role_version = 1
                  AND h.id = 11 AND h.role_version = 1 AND h.change_type = 'INITIAL_MASTER'
                  AND h.actor_type = 'SYSTEM' AND h.actor_member_id IS NULL
                  AND h.previous_role = 'MEMBER' AND h.new_role = 'MASTER'
                  AND m.created_at = ? AND m.updated_at = ? AND m.last_login_at = ? AND h.created_at = ?
                """, Integer.class, CORRECTED, CORRECTED, CORRECTED, CORRECTED)).isOne();
        assertThat(snapshot().get(1)).isEqualTo(before.get(1));
        assertThat(count("applied_at IS NOT NULL AND reverted_at IS NULL")).isEqualTo(4);
        var after = snapshot();
        reject("APPLY", 4);
        run("PREVIEW_REVERT", 4);
        assertThat(snapshot()).isEqualTo(after);
        run("REVERT", 4);
        assertThat(snapshot().subList(0, 3)).isEqualTo(before.subList(0, 3));
        assertThat(count("applied_at IS NOT NULL AND reverted_at IS NOT NULL")).isEqualTo(4);
        reject("REVERT", 4);
        reject("APPLY", 4);
        assertThatThrownBy(() -> add("other", "members.updated_at", 1))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void onlyTheApprovedColumnChangesEvenWhenOtherCellsHaveIdenticalValues() {
        add("test", "members.updated_at", 1);
        add("later", "members.created_at", 1);
        run("APPLY", 1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM members WHERE id = 1 AND created_at = ? AND last_login_at = ?
                  AND updated_at = ? AND version = 7
                """, Integer.class, ORIGINAL, ORIGINAL, CORRECTED)).isOne();
        assertThat(count("batch_ref = 'later' AND applied_at IS NULL")).isOne();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE ops_member_time_v1 SET approved_at = NULL WHERE field_name = 'members.updated_at'",
            "UPDATE ops_member_time_v1 SET original_at = '2099-01-01' WHERE field_name = 'members.updated_at'",
            "UPDATE members SET version = version + 1 WHERE id = 1",
            "UPDATE members SET role_version = role_version + 1 WHERE id = 1",
            "UPDATE members SET updated_at = updated_at + INTERVAL 1 MICROSECOND WHERE id = 1",
            "UPDATE member_role_histories SET role_version = 2",
            "UPDATE members SET last_login_at = NULL WHERE id = 1",
            "DELETE FROM member_role_histories"
    })
    void oneInvalidCellRollsBackTheEntireBatch(String change) {
        plan();
        jdbc.update(change);
        reject("APPLY", 4);
    }

    @Test
    void rejectsUnknownActionsWrongDatabaseEmptyIncompleteAndUnorderedBatches() {
        reject("APPLY", 0);
        reject("APPLY", 1);
        add("test", "members.created_at", 1);
        reject("APPLY", 1); // 보정 후 가입 시각이 마지막 로그인보다 늦다.
        add("test", "members.last_login_at", 1);
        add("test", "members.updated_at", 1);
        reject("APPLY", 2);
        reject("REVERT", 3);
        reject("TYPO", 3);
        assertThatThrownBy(() -> jdbc.execute("CALL ops_repair_member_time_v1('wrong', 'test', 'APPLY', 3)"))
                .isInstanceOf(DataAccessException.class);
        assertThat(count("applied_at IS NULL")).isEqualTo(3);
    }

    @Test
    void recoveryRefusesToOverwriteAChangedCellAfterCommit() {
        plan();
        run("APPLY", 4);
        jdbc.update("UPDATE members SET updated_at = updated_at + INTERVAL 1 MICROSECOND WHERE id = 1");
        reject("REVERT", 4);
    }

    @Test
    void twoOperatorsCanCommitTheSamePlanOnlyOnce() throws Exception {
        plan();
        var barrier = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        Callable<String> apply = () -> {
            barrier.await(10, TimeUnit.SECONDS);
            try {
                run("APPLY", 4);
                return "APPLIED";
            } catch (DataAccessException ex) {
                return ((SQLException) ex.getMostSpecificCause()).getSQLState();
            }
        };
        try {
            var first = pool.submit(apply);
            var second = pool.submit(apply);
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("APPLIED", "45000");
            assertThat(count("applied_at IS NOT NULL")).isEqualTo(4);
            run("REVERT", 4);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void refusesAnExistingTransactionWithoutCommittingTheCallersWork() {
        plan();
        var before = snapshot();
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            try (var statement = connection.createStatement()) {
                statement.execute("START TRANSACTION");
                statement.executeUpdate("UPDATE members SET version = 8 WHERE id = 1");
                assertThatThrownBy(() -> statement.execute(
                        "CALL ops_repair_member_time_v1(DATABASE(), 'test', 'APPLY', 4)"))
                        .isInstanceOf(SQLException.class);
                try (var rs = statement.executeQuery("SELECT version FROM members WHERE id = 1")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getLong(1)).isEqualTo(8L);
                }
                statement.execute("ROLLBACK");
            }
            return null;
        });
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void refusesSchemaDriftBeforeAnyCorrection() {
        // 요청 컬럼 자체는 일치한다. 별도 컬럼의 정밀도 변경만으로 차단되어야 한다.
        add("test", "members.updated_at", 1);
        jdbc.execute("ALTER TABLE members MODIFY last_login_at DATETIME(3) NULL");
        try {
            reject("APPLY", 1);
        } finally {
            jdbc.execute("ALTER TABLE members MODIFY last_login_at DATETIME(6) NULL");
        }
    }

    private void plan() {
        add("test", "members.created_at", 1);
        add("test", "members.last_login_at", 1);
        add("test", "members.updated_at", 1);
        add("test", "member_role_histories.created_at", 11);
    }

    private void add(String batch, String field, long id) {
        jdbc.update("""
                INSERT INTO ops_member_time_v1
                    (batch_ref, field_name, record_id, member_id, expected_version, expected_role_version,
                     original_at, evidence_ref, approved_at)
                VALUES (?, ?, ?, 1, 7, 1, ?, 'fixture-1', UTC_TIMESTAMP(6))
                """, batch, field, id, ORIGINAL);
    }

    private void run(String action, int cells) {
        var result = jdbc.queryForMap("CALL ops_repair_member_time_v1(?, 'test', ?, ?)",
                MYSQL.getDatabaseName(), action, cells);
        assertThat(result).containsEntry("action_taken", action).containsEntry("checked_cells", cells);
    }

    private void reject(String action, int cells) {
        var before = snapshot();
        assertThatThrownBy(() -> run(action, cells))
                .isInstanceOfSatisfying(DataAccessException.class, ex -> {
                    var cause = (SQLException) ex.getMostSpecificCause();
                    assertThat(cause.getSQLState()).isEqualTo("45000");
                });
        assertThat(snapshot()).isEqualTo(before);
    }

    private int count(String condition) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ops_member_time_v1 WHERE " + condition, Integer.class);
    }

    private List<Map<String, Object>> snapshot() {
        var rows = jdbc.queryForList("SELECT * FROM members ORDER BY id");
        rows.addAll(jdbc.queryForList("SELECT * FROM member_role_histories ORDER BY id"));
        rows.addAll(jdbc.queryForList("SELECT * FROM ops_member_time_v1 ORDER BY field_name, record_id"));
        return rows;
    }
}
