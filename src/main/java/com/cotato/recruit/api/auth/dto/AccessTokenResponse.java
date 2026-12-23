package com.cotato.recruit.api.auth.dto;

import com.cotato.recruit.domain.member.entity.Member;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Duration;
import org.springframework.security.oauth2.jwt.Jwt;

public record AccessTokenResponse(
        @Schema(description = "Authorization 헤더에 사용할 Access Token") String accessToken,
        @Schema(example = "Bearer") String tokenType,
        @Schema(description = "발급 시점 기준 유효기간(초)", example = "900") long expiresIn,
        @Schema(description = "재발급 시점의 내 정보. GET /api/auth/me와 동일한 형식") MyInfoResponse member
) {
    public static AccessTokenResponse from(Jwt access, Member member) {
        return new AccessTokenResponse(access.getTokenValue(), "Bearer",
                Duration.between(access.getIssuedAt(), access.getExpiresAt()).getSeconds(),
                MyInfoResponse.from(member));
    }

    @Override
    public String toString() {
        return "AccessTokenResponse[REDACTED]";
    }
}
