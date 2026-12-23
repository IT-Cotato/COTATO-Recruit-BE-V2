package com.cotato.recruit.domain.auth.security;

import com.cotato.recruit.domain.auth.LoginRedirectPolicy;
import com.cotato.recruit.global.exception.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.filter.OncePerRequestFilter;

/** Google로 이동하기 전에 복귀 환경과 경로가 모호하거나 유효하지 않으면 JSON 400으로 응답한다. */
@RequiredArgsConstructor
public class GoogleLoginStartFilter extends OncePerRequestFilter {

    private final LoginRedirectPolicy redirectPolicy;
    private final ApiSecurityHandler apiSecurityHandler;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"GET".equals(request.getMethod()) || !request.getRequestURI()
                .equals(request.getContextPath() + "/oauth2/authorization/google");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        try {
            redirectPolicy.validateClient(singleParameter(request, "client"));
            redirectPolicy.validateReturnTo(singleParameter(request, "returnTo"));
        } catch (IllegalArgumentException exception) {
            apiSecurityHandler.writeError(request, response, ErrorCode.COMMON_BAD_REQUEST);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private String singleParameter(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        if (values == null) return null;
        if (values.length != 1) throw new IllegalArgumentException("Duplicate login parameter");
        return values[0];
    }
}
