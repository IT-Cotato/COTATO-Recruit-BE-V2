package com.cotato.recruit.domain.auth.token;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/** 로그인 한 건의 저장 정보. JWT 원문은 Redis로 보내지 않는다. */
record LoginGrant(UUID sid, long memberId, long generation, String refreshTokenHash, Instant absoluteExpiresAt) {

    static LoginGrant from(Jwt issuedRefresh) {
        Number generation = issuedRefresh.getClaim("generation");
        return new LoginGrant(UUID.fromString(issuedRefresh.getClaimAsString("sid")),
                Long.parseLong(issuedRefresh.getSubject()), generation.longValue(),
                hash(issuedRefresh.getTokenValue()), issuedRefresh.getExpiresAt());
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    @Override
    public String toString() {
        return "LoginGrant[generation=" + generation + "]";
    }
}
