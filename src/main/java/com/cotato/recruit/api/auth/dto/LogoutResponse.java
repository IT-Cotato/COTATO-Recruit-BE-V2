package com.cotato.recruit.api.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record LogoutResponse(@Schema(description = "현재 서비스 로그인 종료 결과", example = "true") boolean loggedOut) {}
