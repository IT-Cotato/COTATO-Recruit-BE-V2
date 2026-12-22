package com.cotato.recruit.api.auth.dto;

import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.entity.MemberStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

public record MyInfoResponse(
        @Schema(description = "회원 ID. 숫자로 변환하지 않고 문자열로 사용", example = "42") String memberId,
        @Schema(description = "Google 표시 이름. 없으면 null", types = {"string", "null"}, example = "지원자") String displayName,
        @Schema(description = "Google에서 검증한 이메일", example = "member@example.com") String email,
        @Schema(description = "현재 회원 권한. 최초 가입 시 MEMBER", example = "MEMBER") MemberRole role,
        @Schema(description = "현재 계정 상태. 차단된 회원의 조회 요청은 403", example = "ACTIVE") MemberStatus status,
        @Schema(description = "회원 정보 버전", example = "0") long version,
        @Schema(description = "가입 일시(UTC)", example = "2026-10-01T00:00:00Z") OffsetDateTime createdAt
) {

    public static MyInfoResponse from(Member member) {
        return new MyInfoResponse(member.getId().toString(), member.getDisplayName(), member.getEmail(),
                member.getRole(), member.getStatus(), member.getVersion(),
                member.getCreatedAt().atOffset(ZoneOffset.UTC));
    }
}
