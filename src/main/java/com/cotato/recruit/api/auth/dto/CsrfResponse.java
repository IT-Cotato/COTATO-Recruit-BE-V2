package com.cotato.recruit.api.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record CsrfResponse(
        @Schema(description = "요청 헤더 이름", example = "X-CSRF-TOKEN") String headerName,
        @Schema(description = "현재 브라우저에 발급한 CSRF 토큰. 실제 응답 값을 사용한다.", example = "csrf-token-example")
        String token
) {}
