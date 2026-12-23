package com.cotato.recruit.api.admin.member.controller;

import com.cotato.recruit.api.admin.member.dto.ChangeMemberRoleRequest;
import com.cotato.recruit.api.admin.member.dto.ChangeMemberRoleResponse;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.member.service.MemberRoleChangeService;
import com.cotato.recruit.global.common.response.ApiResponse;
import com.cotato.recruit.global.common.response.ErrorResponse;
import com.cotato.recruit.global.common.response.ResponseUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AdminMemberRoleController {

    private final MemberRoleChangeService roleChanges;

    @Operation(tags = "회원 권한 관리", summary = "회원 권한 변경", operationId = "changeMemberRole",
            description = """
                    활성 ADMIN과 MASTER가 다른 회원을 승격하거나 강등한다. 본인과 마스터는 변경할 수 없다.
                    목록의 roleVersion을 expectedRoleVersion으로 보낸다. 버전이 일치하고 권한이 같으면
                    이력을 추가하지 않고 changed=false를 반환한다. MEMBER-004이면 목록을 다시 확인한다.
                    """, security = @SecurityRequirement(name = "sessionCookie"),
            parameters = @Parameter(name = "X-CSRF-TOKEN", in = ParameterIn.HEADER, required = true,
                    description = "로그인 후 GET /api/auth/csrf에서 받은 data.token", schema = @Schema(type = "string")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "처리 후 권한과 버전",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON-001 · 잘못된 ID, 권한 또는 버전",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH-001 · 로그인 필요",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403",
            description = "AUTH-002 권한 부족, AUTH-004 이용 제한, AUTH-005 CSRF 오류, MEMBER-002 본인, MEMBER-003 마스터",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "MEMBER-001 · 대상 회원 없음",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409",
            description = "MEMBER-004 권한 버전 충돌, MEMBER-005 차단 회원 승격 불가",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PatchMapping("/api/admin/members/{memberId}/role")
    public ResponseEntity<ApiResponse<ChangeMemberRoleResponse>> change(
            @Parameter(hidden = true) @AuthenticationPrincipal MemberPrincipal principal,
            @Parameter(description = "목록에서 확인한 대상 회원 ID", example = "42") @PathVariable long memberId,
            @Valid @RequestBody ChangeMemberRoleRequest request) {
        var result = roleChanges.change(principal.memberId(), memberId, request.nextRole(), request.expectedRoleVersion());
        return ResponseUtils.ok(ChangeMemberRoleResponse.from(result));
    }
}
