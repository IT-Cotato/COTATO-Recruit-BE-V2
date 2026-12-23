package com.cotato.recruit.api.admin.member.dto;

import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.service.MemberRoleChangeService;
import io.swagger.v3.oas.annotations.media.Schema;

public record ChangeMemberRoleResponse(
        @Schema(example = "42") String memberId,
        MemberRole previousRole,
        MemberRole role,
        @Schema(description = "처리 후 대상 회원의 권한 버전") long roleVersion,
        @Schema(description = "실제 권한 변경 및 이력 저장 여부") boolean changed
) {
    public static ChangeMemberRoleResponse from(MemberRoleChangeService.Result result) {
        return new ChangeMemberRoleResponse(Long.toString(result.memberId()), result.previousRole(), result.role(),
                result.roleVersion(), result.previousRole() != result.role());
    }
}
