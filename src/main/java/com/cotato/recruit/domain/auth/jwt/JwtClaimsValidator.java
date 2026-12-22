package com.cotato.recruit.domain.auth.jwt;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

record JwtClaimsValidator(String issuer, JwtProperties.Token settings, JwtTokenType type, Clock clock)
        implements OAuth2TokenValidator<Jwt> {

    static final OAuth2Error EXPIRED = new OAuth2Error("expired_token");
    private static final OAuth2Error INVALID = new OAuth2Error("invalid_token");

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        Instant now = clock.instant();
        if (!matchesPurpose(jwt) || !validMemberId(jwt.getSubject())
                || !validUuid(jwt.getClaim("sid")) || !validUuid(jwt.getId())
                || !validGeneration(jwt) || !validLifetime(jwt, now)) {
            return OAuth2TokenValidatorResult.failure(INVALID);
        }
        // 유효한 토큰만 만료로 분류한다. exp 시각부터는 재사용할 수 없다.
        return now.isBefore(jwt.getExpiresAt()) ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(EXPIRED);
    }

    private boolean matchesPurpose(Jwt jwt) {
        return type.headerType.equals(jwt.getHeaders().get("typ"))
                && type.name().equals(jwt.getClaim("token_type"))
                && issuer.equals(jwt.getClaims().get("iss"))
                && List.of(settings.audience()).equals(jwt.getAudience());
    }

    private boolean validLifetime(Jwt jwt, Instant now) {
        Instant issuedAt = jwt.getIssuedAt();
        Instant expiresAt = jwt.getExpiresAt();
        Instant notBefore = jwt.getNotBefore();
        return issuedAt != null && expiresAt != null && !issuedAt.isAfter(now) && issuedAt.isBefore(expiresAt)
                && Duration.between(issuedAt, expiresAt).compareTo(settings.ttl()) <= 0
                && (notBefore == null || (!notBefore.isAfter(now) && notBefore.isBefore(expiresAt)));
    }

    private boolean validGeneration(Jwt jwt) {
        if (type == JwtTokenType.ACCESS) return !jwt.hasClaim("generation");
        Object generation = jwt.getClaim("generation");
        return (generation instanceof Long || generation instanceof Integer) && ((Number) generation).longValue() > 0;
    }

    private static boolean validMemberId(String subject) {
        if (subject == null) return false;
        try {
            long id = Long.parseLong(subject);
            return id > 0 && Long.toString(id).equals(subject);
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private static boolean validUuid(Object value) {
        if (!(value instanceof String text)) return false;
        try {
            return UUID.fromString(text).toString().equals(text);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
