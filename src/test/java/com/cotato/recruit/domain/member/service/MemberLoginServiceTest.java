package com.cotato.recruit.domain.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.repository.MemberRepository;
import com.cotato.recruit.global.exception.RecruitException;
import com.cotato.recruit.support.MySqlTestConfiguration;
import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(MySqlTestConfiguration.class)
class MemberLoginServiceTest {

    @Autowired MemberLoginService service;
    @Autowired MemberRepository repository;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        repository.deleteAll();
    }

    @Test
    void firstLoginCreatesAnOrdinaryMember() {
        var member = service.login(profile("subject-A"));
        assertThat(member.getRole()).isEqualTo(MemberRole.MEMBER);
        assertThat(member.getVersion()).isZero();
        assertThat(member.getRoleVersion()).isZero();
        assertThat(member.getCreatedAt()).isNotNull();
    }

    @Test
    void repeatLoginUpdatesProfileWithoutChangingRole() {
        var original = service.login(profile("subject-A"));
        jdbc.update("UPDATE members SET role = 'MASTER', role_version = 1 WHERE id = ?", original.getId());
        var updated = service.login(new GoogleProfile("subject-A", "updated@example.com", "updated"));
        assertThat(updated.getId()).isEqualTo(original.getId());
        assertThat(updated.getRole()).isEqualTo(MemberRole.MASTER);
        assertThat(updated.getEmail()).isEqualTo("updated@example.com");
        assertThat(updated.getVersion()).isEqualTo(1L);
        assertThat(updated.getRoleVersion()).isOne();
    }

    @Test
    void sameEmailDoesNotMergeDifferentGoogleAccountsAndSubjectIsCaseSensitive() {
        service.login(profile("subject-A"));
        service.login(profile("subject-a"));
        assertThat(repository.count()).isEqualTo(2);
    }

    @Test
    void blockedAccountRollsBackProfileUpdate() {
        var original = service.login(profile("subject-A"));
        jdbc.update("UPDATE members SET status = 'BLOCKED' WHERE id = ?", original.getId());
        assertThatThrownBy(() -> service.login(
                new GoogleProfile("subject-A", "changed@example.com", "changed")))
                .isInstanceOf(RecruitException.class);
        var unchanged = repository.findById(original.getId()).orElseThrow();
        assertThat(unchanged.getEmail()).isEqualTo(original.getEmail());
        assertThat(unchanged.getVersion()).isZero();
    }

    @Test
    void concurrentFirstLoginsCreateOnlyOneMember() throws Exception {
        int workers = 6;
        var executor = Executors.newFixedThreadPool(workers);
        var start = new CountDownLatch(1);
        try {
            var futures = new ArrayList<java.util.concurrent.Future<Long>>();
            for (int i = 0; i < workers; i++) {
                futures.add(executor.submit((Callable<Long>) () -> {
                    start.await();
                    return service.login(profile("concurrent-subject")).getId();
                }));
            }
            start.countDown();
            var ids = new ArrayList<Long>();
            for (var future : futures) ids.add(future.get(30, TimeUnit.SECONDS));
            assertThat(ids).containsOnly(ids.get(0));
            assertThat(repository.count()).isEqualTo(1);
            assertThat(repository.findByGoogleSub("concurrent-subject").orElseThrow().getVersion())
                    .isEqualTo((long) workers - 1);
        } finally {
            executor.shutdownNow();
        }
    }

    private GoogleProfile profile(String subject) {
        return new GoogleProfile(subject, "member@example.com", "test member");
    }
}
