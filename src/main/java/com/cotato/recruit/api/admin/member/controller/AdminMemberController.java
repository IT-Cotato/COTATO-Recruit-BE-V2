package com.cotato.recruit.api.admin.member.controller;

import com.cotato.recruit.api.admin.member.dto.MemberListResponse;
import com.cotato.recruit.api.admin.member.dto.MemberRoleHistoryResponse;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.entity.MemberRoleHistory.ChangeType;
import com.cotato.recruit.domain.member.service.MemberListService;
import com.cotato.recruit.domain.member.service.MemberListService.RoleFilter;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.domain.member.service.MemberRoleHistoryService;
import com.cotato.recruit.global.common.response.ApiResponse;
import com.cotato.recruit.global.common.response.ErrorResponse;
import com.cotato.recruit.global.common.response.ResponseUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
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
    private final MemberRoleHistoryService memberRoleHistoryService;

    @Operation(tags = "회원 권한 관리", summary = "회원 목록 조회 및 권한별 집계", operationId = "listAdminMembers",
            description = """
                    활성 ADMIN과 MASTER만 조회한다. 가입일 내림차순, 같은 가입일은 회원 ID 내림차순으로 반환한다.
                    전체 집계는 검색·필터와 무관하며 차단된 회원도 포함한다. 운영진 집계에는 MASTER를 포함한다.
                    """, security = @SecurityRequirement(name = "sessionCookie"))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "전체 집계와 검색 결과",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON-001 · 잘못된 조회 조건",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
            description = "AUTH-002 · 운영진 권한 필요, AUTH-004 · 이용 제한",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public ResponseEntity<ApiResponse<MemberListResponse>> list(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @Parameter(description = "ALL 전체, ADMIN 운영진과 마스터, MEMBER 일반 회원")
            @RequestParam(defaultValue = "ALL") RoleFilter role,
            @Parameter(description = "이름 또는 이메일 부분 검색. 앞뒤 공백을 제거하고 %, _도 문자로 검색한다.",
                    schema = @Schema(maxLength = 320))
            @RequestParam(defaultValue = "") String keyword,
            @Parameter(description = "0부터 시작하는 페이지 번호", schema = @Schema(minimum = "0"))
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "페이지당 회원 수", schema = @Schema(minimum = "1", maximum = "100"))
            @RequestParam(defaultValue = "20") int size) {
        var result = memberListService.list(currentMember(principal), role, keyword, page, size);
        return ResponseUtils.ok(MemberListResponse.from(result));
    }

    @Operation(tags = "회원 권한 관리", summary = "회원 권한 변경 이력 조회", operationId = "listMemberRoleHistories",
            description = """
                    활성 ADMIN과 MASTER만 조회한다. 지정한 조건을 모두 만족하는 이력을 변경 일시 내림차순으로 반환한다.
                    같은 시각에는 이력 ID가 큰 순서이다. 변경 전후 권한은 변경 당시 값이며 이름은 현재 표시 이름이다.
                    최초 마스터 지정은 변경자가 SYSTEM이며 변경자 회원 ID와 이름은 null이다.
                    """, security = @SecurityRequirement(name = "sessionCookie"))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조건에 맞는 권한 변경 이력",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON-001 · 잘못된 조회 조건",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
            description = "AUTH-002 · 운영진 권한 필요, AUTH-004 · 이용 제한",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/role-histories")
    public ResponseEntity<ApiResponse<MemberRoleHistoryResponse>> histories(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @Parameter(description = "권한이 변경된 회원 ID", schema = @Schema(minimum = "1"))
            @RequestParam(required = false) Long targetMemberId,
            @Parameter(description = "권한을 변경한 회원 ID. 지정하면 SYSTEM 이력은 제외된다.", schema = @Schema(minimum = "1"))
            @RequestParam(required = false) Long actorMemberId,
            @Parameter(description = "INITIAL_MASTER 최초 마스터 지정, GRANT_ADMIN 운영진 부여, REVOKE_ADMIN 운영진 회수")
            @RequestParam(required = false) ChangeType changeType,
            @Parameter(description = "0부터 시작하는 페이지 번호", schema = @Schema(minimum = "0"))
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "페이지당 이력 수", schema = @Schema(minimum = "1", maximum = "100"))
            @RequestParam(defaultValue = "20") int size) {
        var result = memberRoleHistoryService.list(currentMember(principal), targetMemberId, actorMemberId,
                changeType, page, size);
        return ResponseUtils.ok(MemberRoleHistoryResponse.from(result));
    }

    private Member currentMember(MemberPrincipal principal) {
        return principal.currentMember().orElseGet(() -> memberLoginService.currentMember(principal.memberId()));
    }
}
