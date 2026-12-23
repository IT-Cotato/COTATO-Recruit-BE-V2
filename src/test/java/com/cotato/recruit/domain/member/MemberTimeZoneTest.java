package com.cotato.recruit.domain.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.cotato.recruit.MasterBootstrapCommand;
import com.cotato.recruit.api.auth.dto.MyInfoResponse;
import com.cotato.recruit.domain.member.service.GoogleProfile;
import com.cotato.recruit.domain.member.service.MasterBootstrapService;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.global.config.TimeConfig;
import com.cotato.recruit.support.MySqlTestConfiguration;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(classes = MasterBootstrapCommand.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Import({MySqlTestConfiguration.class, MemberLoginService.class})
class MemberTimeZoneTest {

    private static final GoogleProfile PROFILE = new GoogleProfile("clock-test", "clock@example.com", "test");
    private static final Instant JOINED = Instant.parse("2026-01-01T00:00:00.123456Z");
    private static final Instant LATER = Instant.parse("2026-01-01T10:00:00.654321Z");
    private static final DateTimeFormatter RAW = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSSSSS")
            .withZone(ZoneOffset.UTC);

    @Autowired MemberLoginService login;
    @Autowired MasterBootstrapService bootstrap;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean Clock clock;

    @BeforeEach
    void prepare() {
        assertThat(ZoneId.systemDefault().getId()).isEqualTo(System.getProperty("member.test.zone"));
        assertThat(jdbc.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        jdbc.update("DELETE FROM member_role_histories");
        jdbc.update("DELETE FROM members");
        when(clock.getZone()).thenReturn(new TimeConfig().clock().getZone());
        when(clock.instant()).thenReturn(JOINED);
    }

    @Test
    void applicationRequiresUtcEvenThoughTheFixtureCanReproduceTheLegacyZone() {
        // 이 테스트 컨텍스트는 main을 거치지 않으므로 서울의 과거 저장 오류도 계속 재현한다.
        if ("Asia/Seoul".equals(System.getProperty("member.test.zone"))) {
            assertThatThrownBy(TimeConfig::requireUtcJvm)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("-Duser.timezone=UTC");
        } else {
            assertThatCode(TimeConfig::requireUtcJvm).doesNotThrowAnyException();
        }
    }

    @Test
    void nativeUpsertKeepsTheFirstJoinTimeAcrossLogins() {
        var member = login.login(PROFILE);
        assertRawMember(JOINED, JOINED, JOINED);
        assertThat(MyInfoResponse.from(member).createdAt()).isEqualTo(JOINED.atOffset(ZoneOffset.UTC));

        when(clock.instant()).thenReturn(LATER);
        var again = login.login(PROFILE);
        assertThat(again.getId()).isEqualTo(member.getId());
        assertRawMember(JOINED, LATER, LATER);
        assertThat(MyInfoResponse.from(again).createdAt()).isEqualTo(JOINED.atOffset(ZoneOffset.UTC));
    }

    @Test
    void masterAuditingWritesBothTheMemberUpdateAndTheHistory() {
        var member = login.login(PROFILE);
        when(clock.instant()).thenReturn(LATER);
        assertThat(bootstrap.initialize(member.getId(), PROFILE.subject()))
                .isEqualTo(MasterBootstrapService.Result.INITIALIZED);
        assertRawMember(JOINED, JOINED, LATER);
        assertThat(jdbc.queryForObject("""
                SELECT CAST(created_at AS CHAR) FROM member_role_histories
                WHERE target_member_id = ? AND change_type = 'INITIAL_MASTER' AND role_version = 1
                """, String.class, member.getId())).isEqualTo(stored(LATER));
    }

    @Test
    void readIndependentlySeededUtcAndLegacyRowsWithoutAWriteRoundTrip() {
        var id = login.login(PROFILE).getId();
        for (int hours : new int[] {0, -9}) {
            Instant raw = JOINED.plusSeconds(hours * 3600L);
            jdbc.update("UPDATE members SET created_at = ? WHERE id = ?", RAW.format(raw), id);
            var response = MyInfoResponse.from(login.currentMember(id));
            assertThat(response.createdAt()).isEqualTo(raw.plusSeconds(readShift()).atOffset(ZoneOffset.UTC));
        }
    }

    private void assertRawMember(Instant created, Instant lastLogin, Instant updated) {
        // DATETIME을 문자열로 꺼내야 JDBC의 역변환으로 쓰기 오류가 상쇄되지 않는다.
        var values = jdbc.queryForObject("""
                SELECT CAST(created_at AS CHAR), CAST(last_login_at AS CHAR), CAST(updated_at AS CHAR)
                FROM members
                """, (rs, row) -> new String[] {rs.getString(1), rs.getString(2), rs.getString(3)});
        assertThat(values).containsExactly(stored(created), stored(lastLogin), stored(updated));
    }

    private String stored(Instant utc) {
        return RAW.format(utc.minusSeconds(readShift()));
    }

    // 서울은 기존 결함의 재현 조건이다. UTC 워커에서는 저장·조회 모두 오차가 없어야 한다.
    private long readShift() {
        return switch (System.getProperty("member.test.zone")) {
            case "Asia/Seoul" -> 32_400L;
            case "UTC" -> 0L;
            default -> throw new IllegalStateException("지원하지 않는 비교 환경");
        };
    }
}
