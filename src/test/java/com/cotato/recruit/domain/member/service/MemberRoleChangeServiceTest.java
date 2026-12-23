package com.cotato.recruit.domain.member.service;

import static com.cotato.recruit.domain.member.entity.MemberRole.ADMIN;
import static com.cotato.recruit.domain.member.entity.MemberRole.MASTER;
import static com.cotato.recruit.domain.member.entity.MemberRole.MEMBER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cotato.recruit.MasterBootstrapCommand;
import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.repository.MemberRepository;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import com.cotato.recruit.support.MySqlTestConfiguration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(classes = MasterBootstrapCommand.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Import({MySqlTestConfiguration.class, MemberLoginService.class, MemberRoleChangeService.class})
class MemberRoleChangeServiceTest {

    @Autowired MemberRoleChangeService changes;
    @Autowired MemberLoginService logins;
    @Autowired MemberRepository members;
    @Autowired MasterBootstrapService bootstrap;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM member_role_histories");
        jdbc.update("DELETE FROM members");
    }

    @Test
    void masterGrantsAndAdminRevokesWithConsecutiveVersionsAcrossRelogin() {
        long master = member("master");
        bootstrap.initialize(master, "master");
        long admin = admin("admin");
        long target = member("target");

        var grant = changes.change(master, target, ADMIN, 0);
        assertThat(grant).isEqualTo(new MemberRoleChangeService.Result(target, MEMBER, ADMIN, 1));
        member("target");
        var revoke = changes.change(admin, target, MEMBER, 1);
        assertThat(revoke).isEqualTo(new MemberRoleChangeService.Result(target, ADMIN, MEMBER, 2));
        var result = members.findById(target).orElseThrow();
        assertThat(result.getVersion()).isEqualTo(3);
        assertThat(result.getRoleVersion()).isEqualTo(2);
        assertThat(jdbc.queryForList("""
                SELECT CONCAT_WS('/', actor_member_id, previous_role, new_role, change_type, role_version)
                FROM member_role_histories
                WHERE target_member_id=? AND actor_type='MEMBER' AND created_at <= UTC_TIMESTAMP(6)
                ORDER BY role_version
                """, String.class, target)).containsExactly(
                master + "/MEMBER/ADMIN/GRANT_ADMIN/1", admin + "/ADMIN/MEMBER/REVOKE_ADMIN/2");
        assertThat(historyCount()).isEqualTo(3);
    }

    @Test
    void noOpDoesNotWriteAndStaleConfirmationCannotUndoANewerChange() {
        long actor = admin("actor");
        long target = member("target");
        var before = members.findById(target).orElseThrow();
        changes.change(actor, target, MEMBER, 0);
        var after = members.findById(target).orElseThrow();
        assertThat(after.getVersion()).isEqualTo(before.getVersion());
        assertThat(after.getUpdatedAt()).isEqualTo(before.getUpdatedAt());
        assertThat(historyCount()).isZero();
        changes.change(actor, target, ADMIN, 0);
        denied(actor, target, MEMBER, 0, ErrorCode.MEMBER_ROLE_CONFLICT);
        assertThat(members.findById(target).orElseThrow().getRole()).isEqualTo(ADMIN);
        assertThat(historyCount()).isOne();
    }

    @Test
    void protectsActorMasterAndInvalidTransitionsBeforeAnyWrite() {
        long master = member("master");
        bootstrap.initialize(master, "master");
        long actor = admin("actor");
        long target = member("target");
        denied(actor, actor, MEMBER, 0, ErrorCode.MEMBER_SELF_ROLE_CHANGE);
        denied(actor, master, MEMBER, 1, ErrorCode.MEMBER_MASTER_PROTECTED);
        denied(actor, target, MASTER, 0, ErrorCode.COMMON_BAD_REQUEST);
        denied(target, actor, MEMBER, 0, ErrorCode.AUTH_ACCESS_DENIED);
        denied(target, Long.MAX_VALUE, ADMIN, 0, ErrorCode.AUTH_ACCESS_DENIED);
        denied(actor, Long.MAX_VALUE, ADMIN, 0, ErrorCode.MEMBER_NOT_FOUND);
        jdbc.update("UPDATE members SET status='BLOCKED' WHERE id=?", actor);
        denied(actor, target, ADMIN, 0, ErrorCode.AUTH_ACCOUNT_BLOCKED);
        jdbc.update("UPDATE members SET status='BLOCKED' WHERE id=?", target);
        denied(master, target, ADMIN, 0, ErrorCode.MEMBER_BLOCKED_GRANT);
        assertThat(historyCount()).isOne();
        assertThat(changes.change(master, actor, MEMBER, 0).role()).isEqualTo(MEMBER);
    }

    @Test
    void failedHistoryInsertRollsBackMemberRoleAuditTimeAndBothVersions() {
        long actor = admin("actor");
        long target = member("target");
        var before = members.findById(target).orElseThrow();
        jdbc.update("""
                INSERT INTO member_role_histories
                (target_member_id, actor_type, actor_member_id, previous_role, new_role, change_type, role_version, created_at)
                VALUES (?, 'MEMBER', ?, 'MEMBER', 'ADMIN', 'GRANT_ADMIN', 1, UTC_TIMESTAMP(6))
                """, target, actor);
        assertThatThrownBy(() -> changes.change(actor, target, ADMIN, 0))
                .isInstanceOf(DataIntegrityViolationException.class);
        var after = members.findById(target).orElseThrow();
        assertThat(after.getRole()).isEqualTo(MEMBER);
        assertThat(after.getVersion()).isEqualTo(before.getVersion());
        assertThat(after.getRoleVersion()).isZero();
        assertThat(after.getUpdatedAt()).isEqualTo(before.getUpdatedAt());
        assertThat(historyCount()).isOne();
    }

    @Test
    void competingGrantsCommitOneVersionAndOneHistory() throws Exception {
        long a = admin("a");
        long b = admin("b");
        long target = member("target");
        assertThat(race(a, target, b, target, ADMIN)).containsExactlyInAnyOrder("OK", "MEMBER-004");
        assertThat(members.findById(target).orElseThrow().getRoleVersion()).isOne();
        assertThat(historyCount()).isOne();
    }

    @Test
    void crossingRevocationsRecheckTheLosingActorsAuthorityAfterLocking() throws Exception {
        long a = admin("a");
        long b = admin("b");
        assertThat(race(a, b, b, a, MEMBER)).containsExactlyInAnyOrder("OK", "AUTH-002");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM member_role_histories h JOIN members actor ON h.actor_member_id=actor.id
                JOIN members target ON h.target_member_id=target.id
                WHERE actor.role='ADMIN' AND target.role='MEMBER' AND h.change_type='REVOKE_ADMIN'
                """, Long.class)).isOne();
        assertThat(historyCount()).isOne();
    }

    private List<String> race(long a, long targetA, long b, long targetB, MemberRole next) throws Exception {
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(attempt(start, a, targetA, next));
            var second = pool.submit(attempt(start, b, targetB, next));
            return List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    private Callable<String> attempt(CyclicBarrier start, long actor, long target, MemberRole next) {
        return () -> {
            start.await(10, TimeUnit.SECONDS);
            try {
                changes.change(actor, target, next, 0);
                return "OK";
            } catch (RecruitException ex) {
                return ex.getErrorCode().getCode();
            }
        };
    }

    private void denied(long actor, long target, MemberRole next, long version, ErrorCode code) {
        assertThatThrownBy(() -> changes.change(actor, target, next, version))
                .isInstanceOfSatisfying(RecruitException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(code));
    }

    private long member(String subject) {
        return logins.login(new GoogleProfile(subject, subject + "@example.test", "테스트")).getId();
    }

    private long admin(String subject) {
        long id = member(subject);
        jdbc.update("UPDATE members SET role='ADMIN' WHERE id=?", id);
        return id;
    }

    private long historyCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM member_role_histories", Long.class);
    }
}
