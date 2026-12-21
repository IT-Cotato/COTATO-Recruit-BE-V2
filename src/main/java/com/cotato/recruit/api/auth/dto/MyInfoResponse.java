package com.cotato.recruit.api.auth.dto;

import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.entity.MemberStatus;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

public record MyInfoResponse(String memberId, String displayName, String email, MemberRole role,
        MemberStatus status, long version, OffsetDateTime createdAt) {

    public static MyInfoResponse from(Member member) {
        return new MyInfoResponse(member.getId().toString(), member.getDisplayName(), member.getEmail(),
                member.getRole(), member.getStatus(), member.getVersion(),
                member.getCreatedAt().atOffset(ZoneOffset.UTC));
    }
}
