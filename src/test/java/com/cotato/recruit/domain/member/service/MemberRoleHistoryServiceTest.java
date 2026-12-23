package com.cotato.recruit.domain.member.service;

import static com.cotato.recruit.domain.member.entity.MemberRole.ADMIN;
import static com.cotato.recruit.domain.member.entity.MemberRole.MASTER;
import static com.cotato.recruit.domain.member.entity.MemberRole.MEMBER;
import static com.cotato.recruit.domain.member.entity.MemberRoleHistory.ChangeType.GRANT_ADMIN;
import static com.cotato.recruit.domain.member.entity.MemberRoleHistory.ChangeType.INITIAL_MASTER;
import static com.cotato.recruit.domain.member.entity.MemberRoleHistory.ChangeType.REVOKE_ADMIN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.cotato.recruit.MasterBootstrapCommand;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.entity.MemberRoleHistory.ActorType;
import com.cotato.recruit.domain.member.repository.MemberRoleHistoryRepository.Row;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import com.cotato.recruit.support.MySqlTestConfiguration;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(classes = MasterBootstrapCommand.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
@Import({MySqlTestConfiguration.class, MemberLoginService.class, MemberRoleChangeService.class,
        MemberRoleHistoryService.class})
class MemberRoleHistoryServiceTest {

    @Autowired MemberRoleHistoryService histories;
    @Autowired MemberRoleChangeService changes;
    @Autowired MasterBootstrapService bootstrap;
    @Autowired MemberLoginService logins;
    @Autowired EntityManagerFactory factory;
    @Autowired JdbcTemplate jdbc;

    private Member master;
    private long operator;
    private long target;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM member_role_histories");
        jdbc.update("DELETE FROM members");
        long id = member("master", "마스터");
        bootstrap.initialize(id, "master");
        master = logins.currentMember(id);
        operator = member("operator", "운영진");
        target = member("target", "회원");
        changes.change(id, operator, ADMIN, 0);
        changes.change(operator, target, ADMIN, 0);
        changes.change(id, target, MEMBER, 1);
    }

    @Test
    void keepsSystemHistoryAndReadsNamesNowButRolesAtChangeTime() {
        var system = histories.list(master, null, null, INITIAL_MASTER, 0, 20).getContent().get(0);
        assertThat(system.getActorType()).isEqualTo(ActorType.SYSTEM);
        assertThat(system.getActorMemberId()).isNull();
        assertThat(system.getActorDisplayName()).isNull();
        assertThat(system.getTargetMemberId()).isEqualTo(master.getId());
        assertThat(system.getPreviousRole()).isEqualTo(MEMBER);
        assertThat(system.getNewRole()).isEqualTo(MASTER);
        assertThat(system.getRoleVersion()).isOne();

        member("operator", "변경된 이름");
        member("target", null);
        var grant = histories.list(master, target, operator, GRANT_ADMIN, 0, 20).getContent().get(0);
        assertThat(grant.getActorType()).isEqualTo(ActorType.MEMBER);
        assertThat(grant.getActorMemberId()).isEqualTo(operator);
        assertThat(grant.getActorDisplayName()).isEqualTo("변경된 이름");
        assertThat(grant.getTargetDisplayName()).isNull();
        assertThat(grant.getNewRole()).isEqualTo(ADMIN);
        assertThat(logins.currentMember(target).getRole()).isEqualTo(MEMBER);
    }

    @Test
    void combinesFiltersAndCountsOnlyMatchingRowsIncludingPastLastPage() {
        var viewer = logins.currentMember(operator);
        changes.change(operator, target, ADMIN, 2);
        var first = histories.list(viewer, target, operator, GRANT_ADMIN, 0, 1);
        assertThat(first.getTotalElements()).isEqualTo(2);
        assertThat(first.getTotalPages()).isEqualTo(2);
        assertThat(first.getContent()).extracting(Row::getRoleVersion).containsExactly(3L);
        assertThat(histories.list(viewer, target, operator, GRANT_ADMIN, 1, 1).getContent())
                .extracting(Row::getRoleVersion).containsExactly(1L);
        var past = histories.list(viewer, target, operator, GRANT_ADMIN, 2, 1);
        assertThat(past.getTotalElements()).isEqualTo(2);
        assertThat(past.getContent()).isEmpty();
        assertThat(histories.list(viewer, target, operator, REVOKE_ADMIN, 0, 20).getContent()).isEmpty();
        assertThat(histories.list(viewer, null, master.getId(), null, 0, 20).getTotalElements()).isEqualTo(2);
        assertThat(histories.list(viewer, null, operator, INITIAL_MASTER, 0, 20).getContent()).isEmpty();
    }

    @Test
    void sortsByTimeThenIdWithoutLosingEventsAtThePageBoundary() {
        jdbc.update("""
                UPDATE member_role_histories SET created_at =
                IF(change_type='INITIAL_MASTER', '2026-01-02 01:00:00', '2026-01-01 01:00:00')
                """);
        var first = histories.list(master, null, null, null, 0, 2);
        var second = histories.list(master, null, null, null, 1, 2);
        assertThat(first.getTotalElements()).isEqualTo(4);
        assertThat(first.getContent()).extracting(Row::getTargetMemberId, Row::getChangeType)
                .containsExactly(tuple(master.getId(), INITIAL_MASTER), tuple(target, REVOKE_ADMIN));
        assertThat(second.getContent()).extracting(Row::getTargetMemberId, Row::getChangeType)
                .containsExactly(tuple(target, GRANT_ADMIN), tuple(operator, GRANT_ADMIN));
    }

    @Test
    void readsOneFullPageWithOneSelectAndOneCountAndNoWrites() {
        var stats = factory.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        var result = histories.list(master, null, null, null, 0, 3);
        assertThat(result.getContent()).extracting(Row::getTargetDisplayName, Row::getActorDisplayName)
                .containsExactly(tuple("회원", "마스터"), tuple("회원", "운영진"), tuple("운영진", "마스터"));
        assertThat(result.getTotalElements()).isEqualTo(4);
        assertThat(stats.getPrepareStatementCount()).isEqualTo(2);
        assertThat(stats.getEntityInsertCount()).isZero();
        assertThat(stats.getEntityUpdateCount()).isZero();
        assertThat(stats.getEntityDeleteCount()).isZero();
    }

    @Test
    void aMemberCannotUseTheActorFilterToClaimTheOperatorsAuthority() {
        var viewer = logins.currentMember(target);
        assertThatThrownBy(() -> histories.list(viewer, null, master.getId(), null, 0, 20))
                .isInstanceOfSatisfying(RecruitException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.AUTH_ACCESS_DENIED));
    }

    private long member(String subject, String name) {
        return logins.login(new GoogleProfile(subject, subject + "@example.test", name)).getId();
    }
}
