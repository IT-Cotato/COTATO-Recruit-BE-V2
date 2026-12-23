package com.cotato.recruit.domain.member.service;

import static com.cotato.recruit.domain.member.service.MasterBootstrapService.Result.ALREADY_INITIALIZED;
import static com.cotato.recruit.domain.member.service.MasterBootstrapService.Result.INITIALIZED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cotato.recruit.MasterBootstrapCommand;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.repository.MemberRepository;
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
@Import({MySqlTestConfiguration.class, MemberLoginService.class})
class MasterBootstrapServiceTest {

    @Autowired MasterBootstrapService bootstrap;
    @Autowired MemberLoginService login;
    @Autowired MemberRepository members;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM member_role_histories");
        jdbc.update("DELETE FROM members");
    }

    @Test
    void grantsOnceAndKeepsTheRoleAndHistoryAcrossLoginAndRetry() {
        var target = member("subject-A");
        assertThat(initialize(target)).isEqualTo(INITIALIZED);
        assertThat(initialize(target)).isEqualTo(ALREADY_INITIALIZED);
        var updated = member("subject-A");
        assertThat(updated.getRole()).isEqualTo(MemberRole.MASTER);
        assertThat(updated.getVersion()).isEqualTo(2L);
        assertThat(updated.getRoleVersion()).isOne();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM member_role_histories
                WHERE target_member_id = ? AND actor_type = 'SYSTEM' AND actor_member_id IS NULL
                    AND previous_role = 'MEMBER' AND new_role = 'MASTER' AND change_type = 'INITIAL_MASTER'
                    AND role_version = 1 AND created_at IS NOT NULL
                """, Long.class, target.getId())).isOne();
        assertThat(historyCount()).isOne();
    }

    @Test
    void requiresAnExactIdentityAndActiveOrdinaryMember() {
        var target = member("subject-A");
        var other = member("subject-a");
        assertThatThrownBy(() -> bootstrap.initialize(0, target.getGoogleSub()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> bootstrap.initialize(target.getId(), " "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> bootstrap.initialize(Long.MAX_VALUE, target.getGoogleSub()))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> bootstrap.initialize(target.getId(), other.getGoogleSub()))
                .isInstanceOf(IllegalStateException.class);
        jdbc.update("UPDATE members SET status = 'BLOCKED' WHERE id = ?", target.getId());
        assertThatThrownBy(() -> initialize(target)).isInstanceOf(IllegalStateException.class);
        jdbc.update("UPDATE members SET role = 'ADMIN' WHERE id = ?", other.getId());
        assertThatThrownBy(() -> initialize(other)).isInstanceOf(IllegalStateException.class);
        assertThat(members.existsByRole(MemberRole.MASTER)).isFalse();
        assertThat(historyCount()).isZero();
    }

    @Test
    void anExistingMasterOrAnEarlierInitializationPreventsReassignment() {
        var first = member("first");
        var other = member("other");
        jdbc.update("UPDATE members SET role = 'MASTER' WHERE id = ?", first.getId());
        assertThat(initialize(first)).isEqualTo(ALREADY_INITIALIZED);
        assertThatThrownBy(() -> initialize(other)).isInstanceOf(IllegalStateException.class);
        assertThat(historyCount()).isZero();

        jdbc.update("UPDATE members SET role = 'MEMBER' WHERE id = ?", first.getId());
        assertThat(initialize(first)).isEqualTo(INITIALIZED);
        jdbc.update("UPDATE members SET role = 'MEMBER' WHERE id = ?", first.getId());
        assertThatThrownBy(() -> initialize(first)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> initialize(other)).isInstanceOf(IllegalStateException.class);
        assertThat(members.existsByRole(MemberRole.MASTER)).isFalse();
        assertThat(historyCount()).isOne();
    }

    @Test
    void aHistoryInsertFailureRollsBackTheFlushedRoleAndBothVersions() {
        var target = member("target");
        var actor = member("actor");
        // 권한 버전 1을 선점해 회원 UPDATE 이후 이력 INSERT의 유일 제약 위반을 유도한다.
        jdbc.update("""
                INSERT INTO member_role_histories
                (target_member_id, actor_type, actor_member_id, previous_role, new_role, change_type, role_version, created_at)
                VALUES (?, 'MEMBER', ?, 'MEMBER', 'ADMIN', 'GRANT_ADMIN', 1, UTC_TIMESTAMP(6))
                """, target.getId(), actor.getId());
        assertThatThrownBy(() -> initialize(target)).isInstanceOf(DataIntegrityViolationException.class);
        var unchanged = members.findById(target.getId()).orElseThrow();
        assertThat(unchanged.getRole()).isEqualTo(MemberRole.MEMBER);
        assertThat(unchanged.getVersion()).isZero();
        assertThat(unchanged.getRoleVersion()).isZero();
        assertThat(historyCount()).isOne();
    }

    @Test
    void concurrentRequestsForOneMemberAreIdempotent() throws Exception {
        var target = member("target");
        assertThat(race(target, target)).containsExactlyInAnyOrder("INITIALIZED", "ALREADY_INITIALIZED");
        assertThat(historyCount()).isOne();
    }

    @Test
    void concurrentRequestsForDifferentMembersCommitOnlyOneMatchingPair() throws Exception {
        assertThat(race(member("first"), member("other"))).containsExactlyInAnyOrder("INITIALIZED", "REJECTED");
        assertThat(historyCount()).isOne();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM members m JOIN member_role_histories h ON m.id = h.target_member_id
                WHERE m.role = 'MASTER' AND m.role_version = h.role_version
                """, Long.class)).isOne();
    }

    private List<String> race(Member first, Member second) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var barrier = new CyclicBarrier(2);
        try {
            var a = pool.submit(attempt(first, barrier));
            var b = pool.submit(attempt(second, barrier));
            return List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    private Callable<String> attempt(Member member, CyclicBarrier barrier) {
        return () -> {
            barrier.await(10, TimeUnit.SECONDS);
            try {
                return initialize(member).name();
            } catch (IllegalStateException | DataIntegrityViolationException expected) {
                return "REJECTED";
            }
        };
    }

    private Member member(String subject) {
        return login.login(new GoogleProfile(subject, "member@example.com", "member"));
    }

    private MasterBootstrapService.Result initialize(Member member) {
        return bootstrap.initialize(member.getId(), member.getGoogleSub());
    }

    private long historyCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM member_role_histories", Long.class);
    }
}
