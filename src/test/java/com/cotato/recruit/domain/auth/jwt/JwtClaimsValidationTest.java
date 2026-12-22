package com.cotato.recruit.domain.auth.jwt;

import static com.cotato.recruit.domain.auth.jwt.JwtTestKeys.NOW;
import static com.cotato.recruit.domain.auth.jwt.JwtTestKeys.SID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class JwtClaimsValidationTest {

    private final JwtTokenProvider provider = new JwtTokenProvider(JwtTestKeys.properties(),
            Clock.fixed(NOW, ZoneOffset.UTC), JwtTestKeys.ACCESS, JwtTestKeys.REFRESH);

    // 발급기의 자체 입력 검사를 거치지 않고 테스트 키로 직접 서명한다.
    private static String sign(Map<String, Object> claims, String type, JWSAlgorithm algorithm, JwtKeyPair key)
            throws JOSEException {
        var header = new JWSHeader.Builder(algorithm).type(new JOSEObjectType(type)).build();
        var builder = new JWTClaimsSet.Builder();
        claims.forEach(builder::claim);
        var signed = new SignedJWT(header, builder.build());
        signed.sign(new RSASSASigner(key.privateKey()));
        return signed.serialize();
    }

    private static Map<String, Object> accessClaims() {
        return new HashMap<>(Map.of("iss", "cotato-recruit", "aud", List.of("cotato-recruit-api"),
                "sub", "42", "sid", SID.toString(), "jti", UUID.randomUUID().toString(),
                "iat", Date.from(NOW), "exp", Date.from(NOW.plusSeconds(900)), "token_type", "ACCESS"));
    }

    private static String signAccess(Map<String, Object> claims) throws JOSEException {
        return sign(claims, "at+jwt", JWSAlgorithm.RS256, JwtTestKeys.ACCESS);
    }

    @Test
    void acceptsAValidIndependentlySignedToken() throws JOSEException {
        assertThat(provider.verifyAccessToken(signAccess(accessClaims())).getSubject()).isEqualTo("42");
    }

    @ParameterizedTest
    @ValueSource(strings = {"iss", "aud", "sub", "sid", "jti", "iat", "exp", "token_type"})
    void rejectsMissingRequiredClaim(String name) throws JOSEException {
        var claims = accessClaims();
        claims.remove(name);
        assertInvalidAccess(signAccess(claims));
    }

    static Stream<Arguments> invalidClaims() {
        return Stream.of(
                Arguments.of("iss", "different-issuer"),
                Arguments.of("aud", List.of("cotato-recruit-refresh")),
                Arguments.of("aud", List.of("cotato-recruit-api", "another-api")),
                Arguments.of("token_type", "REFRESH"),
                Arguments.of("sub", "0"),
                Arguments.of("sub", "-1"),
                Arguments.of("sub", "0042"),
                Arguments.of("sub", "9223372036854775808"),
                Arguments.of("sid", "not-a-uuid"),
                Arguments.of("jti", "1-1-1-1-1"),
                Arguments.of("iat", Date.from(NOW.plusSeconds(1))),
                Arguments.of("nbf", Date.from(NOW.plusSeconds(1))),
                Arguments.of("exp", Date.from(NOW.plusSeconds(901))),
                Arguments.of("exp", Date.from(NOW)),
                Arguments.of("generation", 1L));
    }

    @ParameterizedTest(name = "{index} - {0}")
    @MethodSource("invalidClaims")
    void rejectsInvalidClaim(String name, Object value) throws JOSEException {
        var claims = accessClaims();
        claims.put(name, value);
        assertInvalidAccess(signAccess(claims));
    }

    @Test
    void enforcesHeaderAlgorithmTypeAndKeyIndependently() throws JOSEException {
        assertInvalidAccess(sign(accessClaims(), "at+jwt", JWSAlgorithm.RS512, JwtTestKeys.ACCESS));
        assertInvalidAccess(sign(accessClaims(), "rt+jwt", JWSAlgorithm.RS256, JwtTestKeys.ACCESS));
        assertInvalidAccess(sign(accessClaims(), "at+jwt", JWSAlgorithm.RS256, JwtTestKeys.REFRESH));
    }

    static Stream<Object> invalidGenerations() {
        return Stream.of(null, 0L, -1L, "1", 1.5);
    }

    @ParameterizedTest
    @MethodSource("invalidGenerations")
    void refreshRequiresAPositiveIntegerGeneration(Object generation) throws JOSEException {
        var claims = accessClaims();
        claims.put("aud", List.of("cotato-recruit-refresh"));
        claims.put("token_type", "REFRESH");
        if (generation != null) claims.put("generation", generation);
        String token = sign(claims, "rt+jwt", JWSAlgorithm.RS256, JwtTestKeys.REFRESH);
        assertThatThrownBy(() -> provider.verifyRefreshToken(token))
                .isInstanceOfSatisfying(JwtVerificationException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(JwtVerificationException.Reason.INVALID));
    }

    private void assertInvalidAccess(String token) {
        assertThatThrownBy(() -> provider.verifyAccessToken(token))
                .isInstanceOfSatisfying(JwtVerificationException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(JwtVerificationException.Reason.INVALID));
    }
}
