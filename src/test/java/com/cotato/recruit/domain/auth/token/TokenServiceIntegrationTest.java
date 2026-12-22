package com.cotato.recruit.domain.auth.token;

import static com.cotato.recruit.global.exception.ErrorCode.AUTH_ACCESS_EXPIRED;
import static com.cotato.recruit.global.exception.ErrorCode.AUTH_ACCESS_INVALID;
import static com.cotato.recruit.global.exception.ErrorCode.AUTH_ACCOUNT_BLOCKED;
import static com.cotato.recruit.global.exception.ErrorCode.AUTH_LOGIN_REQUIRED;
import static com.cotato.recruit.global.exception.ErrorCode.AUTH_LOGIN_REVOKED;
import static com.cotato.recruit.global.exception.ErrorCode.AUTH_REFRESH_INVALID;
import static com.cotato.recruit.global.exception.ErrorCode.AUTH_REFRESH_REUSED;
import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.auth.jwt.JwtTestKeys;
import com.cotato.recruit.domain.member.entity.MemberRole;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class TokenServiceIntegrationTest extends TokenIntegrationSupport {

    @Autowired JdbcTemplate jdbc;

    @Test
    void successiveExchangesKeepTheLoginAndAbsoluteDeadline() {
        long member = newMember();
        var first = tokens.startLogin(member);
        var pair = tokens.refresh(first.getTokenValue());
        var next = tokens.refresh(pair.refreshToken().getTokenValue());

        assertThat(LoginGrant.from(first).generation()).isEqualTo(1);
        assertThat(LoginGrant.from(pair.refreshToken()).generation()).isEqualTo(2);
        assertThat(LoginGrant.from(next.refreshToken()).generation()).isEqualTo(3);
        assertThat(next.refreshToken().getExpiresAt()).isEqualTo(first.getExpiresAt());
        assertThat(next.refreshToken().getId()).isNotEqualTo(pair.refreshToken().getId());
        assertThat(next.accessToken().getClaimAsString("sid")).isEqualTo(first.getClaimAsString("sid"));
        assertThat(tokens.authenticate(pair.accessToken().getTokenValue()).getId()).isEqualTo(member);
        assertThat(tokens.authenticate(next.accessToken().getTokenValue()).getId()).isEqualTo(member);
        assertThat(pair.toString()).isEqualTo("TokenPair[REDACTED]");
    }

    @Test
    void replayCancelsTheNewestPairButNotAnotherLogin() {
        long member = newMember();
        var first = tokens.startLogin(member);
        var other = tokens.startLogin(member);
        var pair = tokens.refresh(first.getTokenValue());
        var latest = tokens.refresh(pair.refreshToken().getTokenValue());

        rejects(AUTH_REFRESH_REUSED, () -> tokens.refresh(first.getTokenValue()));
        rejects(AUTH_LOGIN_REVOKED, () -> tokens.authenticate(latest.accessToken().getTokenValue()));
        rejects(AUTH_LOGIN_REVOKED, () -> tokens.refresh(latest.refreshToken().getTokenValue()));
        assertThat(tokens.refresh(other.getTokenValue()).accessToken().getSubject()).isEqualTo(Long.toString(member));
    }

    @Test
    void invalidInputsCannotDeleteAnActiveLogin() {
        var pair = tokens.refresh(tokens.startLogin(newMember()).getTokenValue());
        String access = pair.accessToken().getTokenValue();
        String refresh = pair.refreshToken().getTokenValue();

        rejects(AUTH_ACCESS_INVALID, () -> tokens.authenticate(refresh));
        rejects(AUTH_REFRESH_INVALID, () -> tokens.refresh(access));
        rejects(AUTH_REFRESH_INVALID, () -> tokens.refresh(refresh + ".invalid"));
        rejects(AUTH_REFRESH_INVALID, () -> tokens.logout(access));
        rejects(AUTH_REFRESH_INVALID, () -> tokens.logout(null));
        tokens.authenticate(access);
        tokens.refresh(refresh);
    }

    @Test
    void expiredAccessAndRefreshHaveDifferentErrors() {
        long member = newMember();
        var old = JwtTestKeys.providerAt(Instant.now().minus(Duration.ofDays(8)));
        var sid = UUID.randomUUID();
        String access = old.issueAccessToken(member, sid).getTokenValue();
        String refresh = old.issueRefreshToken(member, sid).getTokenValue();

        rejects(AUTH_ACCESS_EXPIRED, () -> tokens.authenticate(access));
        rejects(AUTH_REFRESH_INVALID, () -> tokens.refresh(refresh));
        rejects(AUTH_REFRESH_INVALID, () -> tokens.logout(refresh));
    }

    @Test
    void logoutIsIdempotentAndOnlyRevokesTheSpecifiedLogin() {
        long member = newMember();
        var pair = tokens.refresh(tokens.startLogin(member).getTokenValue());
        var other = tokens.refresh(tokens.startLogin(member).getTokenValue());
        String refresh = pair.refreshToken().getTokenValue();
        tokens.logout(refresh);
        tokens.logout(refresh);

        rejects(AUTH_LOGIN_REVOKED, () -> tokens.authenticate(pair.accessToken().getTokenValue()));
        rejects(AUTH_LOGIN_REVOKED, () -> tokens.refresh(refresh));
        tokens.authenticate(other.accessToken().getTokenValue());
    }

    @Test
    void sameAccessImmediatelySeesRoleChangesAndBlocking() {
        long member = newMember();
        var pair = tokens.refresh(tokens.startLogin(member).getTokenValue());
        String access = pair.accessToken().getTokenValue();
        assertThat(tokens.authenticate(access).getRole()).isEqualTo(MemberRole.MEMBER);
        jdbc.update("UPDATE members SET role = 'ADMIN' WHERE id = ?", member);
        assertThat(tokens.authenticate(access).getRole()).isEqualTo(MemberRole.ADMIN);
        jdbc.update("UPDATE members SET role = 'MEMBER' WHERE id = ?", member);
        assertThat(tokens.authenticate(access).getRole()).isEqualTo(MemberRole.MEMBER);

        jdbc.update("UPDATE members SET status = 'BLOCKED' WHERE id = ?", member);
        rejects(AUTH_ACCOUNT_BLOCKED, () -> tokens.startLogin(member));
        rejects(AUTH_ACCOUNT_BLOCKED, () -> tokens.authenticate(access));
        rejects(AUTH_ACCOUNT_BLOCKED, () -> tokens.refresh(pair.refreshToken().getTokenValue()));
        tokens.logout(pair.refreshToken().getTokenValue());
        jdbc.update("UPDATE members SET status = 'ACTIVE' WHERE id = ?", member);
        rejects(AUTH_LOGIN_REVOKED, () -> tokens.authenticate(access));
    }

    @Test
    void deletedMemberCannotStartOrContinueALogin() {
        long member = newMember();
        var pair = tokens.refresh(tokens.startLogin(member).getTokenValue());
        jdbc.update("DELETE FROM members WHERE id = ?", member);
        rejects(AUTH_LOGIN_REQUIRED, () -> tokens.startLogin(member));
        rejects(AUTH_LOGIN_REQUIRED, () -> tokens.authenticate(pair.accessToken().getTokenValue()));
        rejects(AUTH_LOGIN_REQUIRED, () -> tokens.refresh(pair.refreshToken().getTokenValue()));
    }
}
