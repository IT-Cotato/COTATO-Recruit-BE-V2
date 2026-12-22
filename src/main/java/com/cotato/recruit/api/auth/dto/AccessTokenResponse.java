package com.cotato.recruit.api.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Duration;
import org.springframework.security.oauth2.jwt.Jwt;

public record AccessTokenResponse(
        @Schema(description = "Authorization 헤더에 사용할 Access Token") String accessToken,
        @Schema(example = "Bearer") String tokenType,
        @Schema(description = "발급 시점 기준 유효기간(초)", example = "900") long expiresIn
) {
    public static AccessTokenResponse from(Jwt access) {
        return new AccessTokenResponse(access.getTokenValue(), "Bearer",
                Duration.between(access.getIssuedAt(), access.getExpiresAt()).getSeconds());
    }

    @Override
    public String toString() {
        return "AccessTokenResponse[REDACTED]";
    }
}
