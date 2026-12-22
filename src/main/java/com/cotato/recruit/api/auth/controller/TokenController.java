package com.cotato.recruit.api.auth.controller;

import com.cotato.recruit.api.auth.dto.AccessTokenResponse;
import com.cotato.recruit.api.auth.dto.LogoutResponse;
import com.cotato.recruit.domain.auth.security.JwtCookies;
import com.cotato.recruit.domain.auth.token.TokenService;
import com.cotato.recruit.global.common.response.ApiResponse;
import com.cotato.recruit.global.common.response.ResponseUtils;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@Profile("jwt & redis")
@RequiredArgsConstructor
public class TokenController {

    private final TokenService tokens;
    private final JwtCookies cookies;

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AccessTokenResponse>> refresh(
            HttpServletRequest request, HttpServletResponse response) {
        try {
            var pair = tokens.refresh(cookies.readRefresh(request));
            cookies.writeRefresh(response, pair.refreshToken());
            return ResponseUtils.ok(AccessTokenResponse.from(pair.accessToken()));
        } catch (RecruitException exception) {
            clearInvalidCookie(response, exception);
            throw exception;
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<LogoutResponse>> logout(
            HttpServletRequest request, HttpServletResponse response) {
        try {
            tokens.logout(cookies.readRefresh(request));
        } catch (RecruitException exception) {
            clearInvalidCookie(response, exception);
            throw exception;
        }
        cookies.clearRefresh(response);
        cookies.csrfRepository().saveToken(null, request, response);
        return ResponseUtils.ok(new LogoutResponse(true));
    }

    private void clearInvalidCookie(HttpServletResponse response, RecruitException exception) {
        // 장애 시 폐기 성공 여부를 알 수 없다. 로그아웃 재시도를 위해 쿠키를 유지한다.
        if (exception.getErrorCode() != ErrorCode.AUTH_STORE_UNAVAILABLE) cookies.clearRefresh(response);
    }
}
