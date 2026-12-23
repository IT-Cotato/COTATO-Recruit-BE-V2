package com.cotato.recruit.api.auth.controller;

import com.cotato.recruit.api.auth.dto.AccessTokenResponse;
import com.cotato.recruit.api.auth.dto.LogoutResponse;
import com.cotato.recruit.domain.auth.security.JwtCookies;
import com.cotato.recruit.domain.auth.token.TokenService;
import com.cotato.recruit.global.common.response.ApiResponse;
import com.cotato.recruit.global.common.response.ResponseUtils;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import io.swagger.v3.oas.annotations.Operation;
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

    @Operation(tags = "인증", summary = "Access 발급 및 Refresh 교체", operationId = "refreshTokens",
            description = """
                    Google 로그인 복귀·새로고침 또는 AUTH-006 발생 시 한 번 호출한다.
                    브라우저가 Refresh 쿠키를 보내고 새 쿠키를 저장한다. 응답의 Access는 메모리에 보관한다.
                    data.member는 재발급 시 조회한 내 정보이다. 로그인 직후 별도 /me 요청은 생략할 수 있다.
                    동일 Refresh의 중복 사용은 해당 로그인을 종료한다. 타임아웃 시 자동 재전송하지 않는다.
                    """)
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AccessTokenResponse>> refresh(
            HttpServletRequest request, HttpServletResponse response) {
        try {
            var pair = tokens.refresh(cookies.readRefresh(request));
            cookies.writeRefresh(response, pair.refreshToken());
            return ResponseUtils.ok(AccessTokenResponse.from(pair.accessToken(), pair.member()));
        } catch (RecruitException exception) {
            clearInvalidCookie(response, exception);
            throw exception;
        }
    }

    @Operation(tags = "인증", summary = "현재 로그인 종료", operationId = "logout",
            description = "Refresh 쿠키로 현재 Redis 로그인을 폐기한다. 성공 시 쿠키와 클라이언트의 Access를 지운다.")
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
