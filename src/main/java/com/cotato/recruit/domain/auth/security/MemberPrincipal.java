package com.cotato.recruit.domain.auth.security;

import com.cotato.recruit.domain.member.entity.Member;
import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;
import java.util.Optional;

/** 세션에는 ID만 남긴다. Bearer 인증에서 조회한 회원은 해당 요청 안에서만 사용한다. */
public final class MemberPrincipal implements Principal, Serializable {

    @Serial
    private static final long serialVersionUID = 0L;
    private final long memberId;
    private final transient Member current;

    public MemberPrincipal(long memberId) {
        this.memberId = memberId;
        this.current = null;
    }

    public MemberPrincipal(Member current) {
        this.memberId = current.getId();
        this.current = current;
    }

    public long memberId() {
        return memberId;
    }

    public Optional<Member> currentMember() {
        return Optional.ofNullable(current);
    }

    @Override
    public String getName() {
        return Long.toString(memberId);
    }
}
