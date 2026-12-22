package com.cotato.recruit.domain.auth.jwt;

import static com.cotato.recruit.domain.auth.jwt.JwtTestKeys.NOW;
import static com.cotato.recruit.domain.auth.jwt.JwtTestKeys.SID;
import static com.cotato.recruit.domain.auth.jwt.JwtVerificationException.Reason.EXPIRED;
import static com.cotato.recruit.domain.auth.jwt.JwtVerificationException.Reason.INVALID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jwt.Jwt;

class JwtTokenProviderTest {

    private final JwtTokenProvider provider = at(NOW);

    private static JwtTokenProvider at(Instant now) {
        return new JwtTokenProvider(JwtTestKeys.properties(), Clock.fixed(now, ZoneOffset.UTC),
                JwtTestKeys.ACCESS, JwtTestKeys.REFRESH);
    }

    @Test
    void accessContainsOnlyInternalIdsAndAuthenticationMetadata() {
        Jwt access = provider.verifyAccessToken(provider.issueAccessToken(42, SID).getTokenValue());
        assertThat(access.getHeaders()).containsEntry("alg", "RS256").containsEntry("typ", "at+jwt");
        assertThat(access.getClaims()).containsOnlyKeys("iss", "aud", "sub", "sid", "jti", "iat", "exp", "token_type")
                .containsEntry("iss", "cotato-recruit").containsEntry("token_type", "ACCESS")
                .containsEntry("sub", "42").containsEntry("sid", SID.toString());
        assertThat(access.getAudience()).containsExactly("cotato-recruit-api");
        assertThat(access.getIssuedAt()).isEqualTo(NOW);
        assertThat(access.getExpiresAt()).isEqualTo(NOW.plusSeconds(900));
        assertThat(UUID.fromString(access.getId())).isNotEqualTo(SID);
    }

    @Test
    void refreshHasItsOwnAudienceIdAndGeneration() {
        Jwt refresh = provider.verifyRefreshToken(provider.issueRefreshToken(42, SID).getTokenValue());
        assertThat(refresh.getHeaders()).containsEntry("alg", "RS256").containsEntry("typ", "rt+jwt");
        assertThat(refresh.getClaims()).containsOnlyKeys("iss", "aud", "sub", "sid", "jti", "iat", "exp",
                "token_type", "generation").containsEntry("generation", 1L).containsEntry("token_type", "REFRESH")
                .containsEntry("sid", SID.toString()).containsEntry("sub", "42");
        assertThat(refresh.getAudience()).containsExactly("cotato-recruit-refresh");
        assertThat(refresh.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        var first = provider.issueAccessToken(42, SID);
        var second = provider.issueAccessToken(42, SID);
        assertThat(first.getId()).isNotEqualTo(refresh.getId()).isNotEqualTo(second.getId());
    }

    @Test
    void laterRefreshPreservesLoginAndAbsoluteExpiry() {
        Jwt first = provider.issueRefreshToken(42, SID);
        var later = at(NOW.plus(Duration.ofDays(6)));
        Jwt next = later.verifyRefreshToken(later.issueNextRefreshToken(first.getTokenValue()).getTokenValue());
        assertThat(next.getClaims()).containsEntry("generation", 2L).containsEntry("sid", SID.toString());
        assertThat(next.getId()).isNotEqualTo(first.getId());
        assertThat(next.getExpiresAt()).isEqualTo(first.getExpiresAt());
        assertThat(Duration.between(next.getIssuedAt(), next.getExpiresAt())).isEqualTo(Duration.ofDays(1));
        Jwt third = later.issueNextRefreshToken(next.getTokenValue());
        assertThat(third.getClaims()).containsEntry("generation", 3L);
        assertThat(third.getExpiresAt()).isEqualTo(first.getExpiresAt());
        assertRejected(() -> at(first.getExpiresAt()).issueNextRefreshToken(third.getTokenValue()), EXPIRED);
    }

    @Test
    void rejectsCrossUseEvenWhenMemberAndLoginMatch() {
        String access = provider.issueAccessToken(42, SID).getTokenValue();
        String refresh = provider.issueRefreshToken(42, SID).getTokenValue();
        assertRejected(() -> provider.verifyRefreshToken(access), INVALID);
        assertRejected(() -> provider.issueNextRefreshToken(access), INVALID);
        assertRejected(() -> provider.verifyAccessToken(refresh), INVALID);
    }

    @Test
    void expirationIsExclusiveForBothTypes() {
        Jwt access = provider.issueAccessToken(42, SID);
        Jwt refresh = provider.issueRefreshToken(42, SID);
        at(access.getExpiresAt().minusMillis(1)).verifyAccessToken(access.getTokenValue());
        at(refresh.getExpiresAt().minusMillis(1)).verifyRefreshToken(refresh.getTokenValue());
        assertRejected(() -> at(access.getExpiresAt()).verifyAccessToken(access.getTokenValue()), EXPIRED);
        assertRejected(() -> at(refresh.getExpiresAt()).verifyRefreshToken(refresh.getTokenValue()), EXPIRED);
    }

    @Test
    void rejectsASignatureChangeBeforeClassifyingExpiry() {
        Jwt access = provider.issueAccessToken(42, SID);
        String value = access.getTokenValue();
        int offset = value.lastIndexOf('.') + 1;
        String changed = value.substring(0, offset) + (value.charAt(offset) == 'A' ? 'B' : 'A')
                + value.substring(offset + 1);
        assertRejected(() -> at(access.getExpiresAt()).verifyAccessToken(changed), INVALID);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "invalid", "a.b.c"})
    void rejectsMalformedInputWithoutPropagatingParserDetails(String raw) {
        assertRejected(() -> provider.verifyAccessToken(raw), INVALID);
        assertRejected(() -> provider.verifyRefreshToken(raw), INVALID);
    }

    @Test
    void refusesInvalidIssuanceParameters() {
        assertThatThrownBy(() -> provider.issueAccessToken(0, SID)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> provider.issueRefreshToken(42, null)).isInstanceOf(IllegalArgumentException.class);
    }

    private static void assertRejected(Runnable action, JwtVerificationException.Reason reason) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(JwtVerificationException.class, ex -> {
            assertThat(ex.reason()).isEqualTo(reason);
            assertThat(ex.getCause()).isNull();
        });
    }
}
