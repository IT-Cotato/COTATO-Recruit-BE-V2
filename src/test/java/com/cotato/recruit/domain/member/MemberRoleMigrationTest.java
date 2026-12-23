package com.cotato.recruit.domain.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;

class MemberRoleMigrationTest {

    @Test
    void upgradePreservesExistingMembersAndEnforcesMasterAndHistoryConstraints() {
        try (var mysql = new MySQLContainer("mysql:8.4")) {
            mysql.start();
            var dataSource = new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
            var jdbc = new JdbcTemplate(dataSource);
            Flyway.configure().dataSource(dataSource).target("2").load().migrate();
            jdbc.update("""
                    INSERT INTO members (id, google_sub, email, role, version) VALUES
                    (1, 'one', 'one@example.com', 'MEMBER', 7),
                    (2, 'two', 'two@example.com', 'ADMIN', 3),
                    (3, 'three', 'three@example.com', 'MASTER', 5)
                    """);

            Flyway.configure().dataSource(dataSource).load().migrate();
            assertThat(jdbc.queryForList("SELECT role FROM members ORDER BY id", String.class))
                    .containsExactly("MEMBER", "ADMIN", "MASTER");
            assertThat(jdbc.queryForList("SELECT version FROM members ORDER BY id", Long.class))
                    .containsExactly(7L, 3L, 5L);
            assertThat(jdbc.queryForList("SELECT role_version FROM members", Long.class)).containsOnly(0L);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM member_role_histories", Long.class)).isZero();

            assertThatThrownBy(() -> jdbc.update("UPDATE members SET role = 'MASTER' WHERE id = 1"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> jdbc.update("UPDATE members SET role_version = -1 WHERE id = 1"))
                    .isInstanceOf(DataAccessException.class).hasMessageContaining("ck_members_role_version");

            history(jdbc, 1, 3, "MEMBER", "ADMIN", "GRANT_ADMIN", 1);
            history(jdbc, 1, 3, "ADMIN", "MEMBER", "REVOKE_ADMIN", 2);
            assertThatThrownBy(() -> history(jdbc, 1, 3, "MEMBER", "ADMIN", "GRANT_ADMIN", 2))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> history(jdbc, 1, 1, "MEMBER", "ADMIN", "GRANT_ADMIN", 3))
                    .isInstanceOf(DataAccessException.class).hasMessageContaining("ck_role_history_transition");
            assertThatThrownBy(() -> history(jdbc, 1, 3, "MEMBER", "MASTER", "INITIAL_MASTER", 3))
                    .isInstanceOf(DataAccessException.class).hasMessageContaining("ck_role_history_transition");
            assertThatThrownBy(() -> history(jdbc, 1, 99, "MEMBER", "ADMIN", "GRANT_ADMIN", 3))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> jdbc.update("DELETE FROM members WHERE id = 1"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    private void history(JdbcTemplate jdbc, long target, long actor, String before, String after,
            String type, long version) {
        jdbc.update("""
                INSERT INTO member_role_histories
                (target_member_id, actor_type, actor_member_id, previous_role, new_role, change_type, role_version, created_at)
                VALUES (?, 'MEMBER', ?, ?, ?, ?, ?, UTC_TIMESTAMP(6))
                """, target, actor, before, after, type, version);
    }
}
