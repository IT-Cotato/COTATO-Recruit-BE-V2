package com.cotato.recruit.domain.auth.token;

import com.cotato.recruit.domain.auth.jwt.JwtTokenProvider;
import com.cotato.recruit.domain.auth.jwt.JwtVerificationException;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;

@RequiredArgsConstructor
public final class TokenService {

    private final JwtTokenProvider jwt;
    private final LoginGrantRepository grants;
    private final MemberLoginService members;

    /** Google 로그인으로 확인한 회원에게 최초 Refresh Token만 전달한다. */
    public Jwt startLogin(long memberId) {
        members.currentMember(memberId);
        Jwt refresh = jwt.issueRefreshToken(memberId, UUID.randomUUID());
        grants.create(LoginGrant.from(refresh));
        return refresh;
    }

    public TokenPair refresh(String refreshToken) {
        Jwt next;
        try {
            next = jwt.issueNextRefreshToken(refreshToken);
        } catch (JwtVerificationException ex) {
            throw new RecruitException(ErrorCode.AUTH_REFRESH_INVALID);
        }

        LoginGrant grant = LoginGrant.from(next);
        Member member = members.currentMember(grant.memberId());
        // 서명이 실패해도 기존 토큰을 잃지 않도록 두 후보를 모두 만든 뒤 교체한다.
        Jwt access = jwt.issueAccessToken(grant.memberId(), grant.sid());
        grants.rotate(grant, LoginGrant.hash(refreshToken));
        return new TokenPair(access, next, member);
    }

    public Member authenticate(String accessToken) {
        Jwt access;
        try {
            access = jwt.verifyAccessToken(accessToken);
        } catch (JwtVerificationException ex) {
            throw new RecruitException(ex.reason() == JwtVerificationException.Reason.EXPIRED
                    ? ErrorCode.AUTH_ACCESS_EXPIRED : ErrorCode.AUTH_ACCESS_INVALID);
        }

        long memberId = Long.parseLong(access.getSubject());
        Member member = members.currentMember(memberId);
        grants.touch(UUID.fromString(access.getClaimAsString("sid")), memberId);
        return member;
    }

    /** Access 만료 또는 계정 차단 후에도 유효한 Refresh로 해당 로그인만 종료할 수 있다. */
    public void logout(String refreshToken) {
        Jwt refresh;
        try {
            refresh = jwt.verifyRefreshToken(refreshToken);
        } catch (JwtVerificationException ex) {
            throw new RecruitException(ErrorCode.AUTH_REFRESH_INVALID);
        }
        grants.revoke(UUID.fromString(refresh.getClaimAsString("sid")), Long.parseLong(refresh.getSubject()));
    }

    public record TokenPair(Jwt accessToken, Jwt refreshToken, Member member) {
        @Override
        public String toString() {
            return "TokenPair[REDACTED]";
        }
    }
}
