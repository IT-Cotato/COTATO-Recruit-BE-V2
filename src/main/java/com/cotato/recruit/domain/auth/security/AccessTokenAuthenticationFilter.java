package com.cotato.recruit.domain.auth.security;

import com.cotato.recruit.domain.auth.token.TokenService;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

@RequiredArgsConstructor
public final class AccessTokenAuthenticationFilter extends OncePerRequestFilter {

    private static final String PREFIX = "Bearer ";
    private static final Set<String> COOKIE_ENDPOINTS =
            Set.of("/api/auth/csrf", "/api/auth/refresh", "/api/auth/logout");

    private final TokenService tokens;
    private final ApiSecurityHandler errors;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        // 재발급과 로그아웃은 Access가 만료된 상태에서도 Refresh와 CSRF로 처리한다.
        return !path.startsWith("/api/") || COOKIE_ENDPOINTS.contains(path) || "OPTIONS".equals(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var headers = request.getHeaders(HttpHeaders.AUTHORIZATION);
        if (!headers.hasMoreElements()) {
            chain.doFilter(request, response);
            return;
        }
        String header = headers.nextElement();
        if (headers.hasMoreElements() || !header.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            errors.writeError(request, response, ErrorCode.AUTH_ACCESS_INVALID);
            return;
        }
        try {
            var member = tokens.authenticate(header.substring(PREFIX.length()));
            var authority = new SimpleGrantedAuthority("ROLE_" + member.getRole().name());
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    new MemberPrincipal(member), null, List.of(authority)));
            SecurityContextHolder.setContext(context);
        } catch (RecruitException exception) {
            errors.writeError(request, response, exception.getErrorCode());
            return;
        }
        chain.doFilter(request, response);
    }
}
