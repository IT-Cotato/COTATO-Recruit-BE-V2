package com.cotato.recruit.domain.auth.security;

import com.cotato.recruit.domain.auth.LoginRedirectPolicy;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

@Component
@RequiredArgsConstructor
public class GoogleLoginHandler implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

    private final LoginRedirectPolicy redirectPolicy;
    private final SecurityContextRepository securityContextRepository;
    private final OAuth2AuthorizedClientService authorizedClientService;
    private final Optional<JwtLoginCompletion> jwtLogin;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException {
        var user = (GoogleOidcUserService.GoogleMemberUser) authentication.getPrincipal();
        var oauth = (OAuth2AuthenticationToken) authentication;
        // Google API를 사용하지 않으므로 공급자 토큰을 보관하지 않는다.
        authorizedClientService.removeAuthorizedClient(oauth.getAuthorizedClientRegistrationId(), oauth.getName());
        String client = (String) request.getAttribute(GoogleAuthorizationRequestRepository.CLIENT);
        String returnTo = (String) request.getAttribute(GoogleAuthorizationRequestRepository.RETURN_TO);
        if (jwtLogin.isPresent()) {
            var login = jwtLogin.get();
            SecurityContextHolder.clearContext();
            try {
                login.complete(user.memberId(), response);
            } catch (RecruitException exception) {
                ErrorCode error = exception.getErrorCode();
                String code = error == ErrorCode.AUTH_ACCOUNT_BLOCKED || error == ErrorCode.AUTH_STORE_UNAVAILABLE
                        ? error.getCode() : "COMMON-005";
                response.sendRedirect(redirectPolicy.failureUrl(client, code));
                return;
            } catch (DataAccessException | TransactionException | JwtException exception) {
                response.sendRedirect(redirectPolicy.failureUrl(client, "COMMON-005"));
                return;
            }
        } else {
            saveSession(user.memberId(), request, response);
        }
        response.sendRedirect(redirectPolicy.successUrl(client, returnTo));
    }

    private void saveSession(long memberId, HttpServletRequest request, HttpServletResponse response) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new MemberPrincipal(memberId), null, List.of()));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        if (jwtLogin.isPresent()) JwtLoginCompletion.invalidateTemporarySession(request);
        String code = exception instanceof OAuth2AuthenticationException oauth
                ? oauth.getError().getErrorCode() : "authentication_service_error";
        String publicCode = switch (code) {
            case "access_denied" -> "OAUTH-001";
            case "authorization_request_not_found", "invalid_state_parameter" -> "OAUTH-002";
            case "account_blocked" -> "AUTH-004";
            case "authentication_service_error" -> "COMMON-005";
            default -> "OAUTH-003";
        };
        String client = "OAUTH-002".equals(publicCode) ? null
                : (String) request.getAttribute(GoogleAuthorizationRequestRepository.CLIENT);
        response.sendRedirect(redirectPolicy.failureUrl(client, publicCode));
    }
}
