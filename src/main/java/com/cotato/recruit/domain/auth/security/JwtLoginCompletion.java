package com.cotato.recruit.domain.auth.security;

import com.cotato.recruit.domain.auth.token.TokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Google 인증 요청을 보관한 임시 세션과 서비스 로그인 수명을 분리한다. */
@Component
@Profile("jwt & redis")
@RequiredArgsConstructor
public class JwtLoginCompletion {

    private final TokenService tokens;
    private final JwtCookies cookies;

    public void complete(long memberId, HttpServletResponse response) {
        cookies.writeRefresh(response, tokens.startLogin(memberId));
    }

    public void clearTemporarySession(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        var session = request.getSession(false);
        if (session != null) session.invalidate();
    }
}
