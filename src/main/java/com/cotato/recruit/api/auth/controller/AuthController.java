package com.cotato.recruit.api.auth.controller;

import com.cotato.recruit.api.auth.dto.MyInfoResponse;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.global.common.response.ApiResponse;
import com.cotato.recruit.global.common.response.ResponseUtils;
import java.util.Map;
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

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<MyInfoResponse>> me(@AuthenticationPrincipal MemberPrincipal principal) {
        return ResponseUtils.ok(MyInfoResponse.from(memberLoginService.currentMember(principal.memberId())));
    }

    @GetMapping("/csrf")
    public ResponseEntity<ApiResponse<Map<String, String>>> csrf(CsrfToken token) {
        return ResponseUtils.ok(Map.of("headerName", token.getHeaderName(), "token", token.getToken()));
    }
}
