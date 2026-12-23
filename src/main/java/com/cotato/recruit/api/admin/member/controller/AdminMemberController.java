package com.cotato.recruit.api.admin.member.controller;

import com.cotato.recruit.api.admin.member.dto.MemberListResponse;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.member.service.MemberListService;
import com.cotato.recruit.domain.member.service.MemberListService.RoleFilter;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.global.common.response.ApiResponse;
import com.cotato.recruit.global.common.response.ResponseUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/members")
@RequiredArgsConstructor
public class AdminMemberController {

    private final MemberListService memberListService;
    private final MemberLoginService memberLoginService;

    @GetMapping
    public ResponseEntity<ApiResponse<MemberListResponse>> list(
            @AuthenticationPrincipal MemberPrincipal principal,
            @RequestParam(defaultValue = "ALL") RoleFilter role,
            @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var actor = principal.currentMember().orElseGet(() -> memberLoginService.currentMember(principal.memberId()));
        return ResponseUtils.ok(MemberListResponse.from(memberListService.list(actor, role, keyword, page, size)));
    }
}
