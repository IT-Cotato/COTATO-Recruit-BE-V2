package com.cotato.recruit.domain.auth.security;

import java.io.Serializable;
import java.security.Principal;

/** 세션에는 Google 토큰·이메일·과거 역할 대신 내부 회원 ID만 보관한다. */
public record MemberPrincipal(long memberId) implements Principal, Serializable {

    @Override
    public String getName() {
        return Long.toString(memberId);
    }
}
