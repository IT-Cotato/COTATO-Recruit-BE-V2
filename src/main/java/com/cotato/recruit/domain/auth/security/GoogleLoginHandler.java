package com.cotato.recruit.domain.auth.security;

import com.cotato.recruit.domain.auth.LoginRedirectPolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GoogleLoginHandler implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

    private final LoginRedirectPolicy redirectPolicy;
    private final SecurityContextRepository securityContextRepository;
    private final OAuth2AuthorizedClientService authorizedClientService;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException {
        var user = (GoogleOidcUserService.GoogleMemberUser) authentication.getPrincipal();
        var oauth = (OAuth2AuthenticationToken) authentication;
        // Google API를 사용하지 않으므로 공급자 토큰을 보관하지 않는다.
        authorizedClientService.removeAuthorizedClient(oauth.getAuthorizedClientRegistrationId(), oauth.getName());
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new MemberPrincipal(user.memberId()), null, List.of()));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
        String returnTo = (String) request.getAttribute(GoogleAuthorizationRequestRepository.RETURN_TO);
        response.sendRedirect(redirectPolicy.successUrl(returnTo));
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        String code = exception instanceof OAuth2AuthenticationException oauth
                ? oauth.getError().getErrorCode() : "authentication_service_error";
        String publicCode = switch (code) {
            case "access_denied" -> "OAUTH-001";
            case "authorization_request_not_found", "invalid_state_parameter" -> "OAUTH-002";
            case "account_blocked" -> "AUTH-004";
            case "authentication_service_error" -> "COMMON-005";
            default -> "OAUTH-003";
        };
        response.sendRedirect(redirectPolicy.failureUrl(publicCode));
    }
}
