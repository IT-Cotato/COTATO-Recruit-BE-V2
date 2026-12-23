package com.cotato.recruit.api.auth.controller;

import com.cotato.recruit.api.auth.dto.CsrfResponse;
import com.cotato.recruit.api.auth.dto.MyInfoResponse;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.global.common.response.ApiResponse;
import com.cotato.recruit.global.common.response.ErrorResponse;
import com.cotato.recruit.global.common.response.ResponseUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final MemberLoginService memberLoginService;

    @Operation(tags = "회원", summary = "내 회원 정보 조회", operationId = "getMyInfo",
            description = """
                    Google 로그인 복귀 후 또는 새로고침 시 호출한다. 현재 DB의 권한과 계정 상태를 조회한다.
                    세션 유휴 만료(60분) 또는 비로그인은 401, 이용 제한은 403으로 구분한다.
                    """, security = @SecurityRequirement(name = "sessionCookie"))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "로그인한 회원",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = """
                    {"success":false,"status":401,"code":"AUTH-001","message":"로그인이 필요합니다.",
                     "method":"GET","path":"/api/auth/me","timestamp":"2026-10-01 09:00:00"}
                    """)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "AUTH-004 · 이용 제한",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = """
                    {"success":false,"status":403,"code":"AUTH-004","message":"이용이 제한된 계정입니다.",
                     "method":"GET","path":"/api/auth/me","timestamp":"2026-10-01 09:00:00"}
                    """)))
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<MyInfoResponse>> me(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal) {
        var member = principal.currentMember().orElseGet(() -> memberLoginService.currentMember(principal.memberId()));
        return ResponseUtils.ok(MyInfoResponse.from(member));
    }

    @Operation(tags = "인증", summary = "CSRF 토큰 조회", operationId = "getCsrfToken",
            description = """
                    비로그인 상태에서도 호출할 수 있다. 로그인 후에는 기존 토큰을 버리고 다시 조회한다.
                    쿠키를 사용하는 인증 POST 요청에 data.headerName을 헤더 이름으로, data.token을 값으로 사용한다.
                    """)
    @GetMapping("/csrf")
    public ResponseEntity<ApiResponse<CsrfResponse>> csrf(@Parameter(hidden = true) CsrfToken token) {
        return ResponseUtils.ok(new CsrfResponse(token.getHeaderName(), token.getToken()));
    }
}
