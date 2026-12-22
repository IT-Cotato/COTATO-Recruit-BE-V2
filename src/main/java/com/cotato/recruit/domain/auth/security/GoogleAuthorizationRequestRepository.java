package com.cotato.recruit.domain.auth.security;

import com.cotato.recruit.domain.auth.AuthProperties;
import com.cotato.recruit.domain.auth.LoginRedirectPolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GoogleAuthorizationRequestRepository implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    static final String RETURN_TO = "recruit.returnTo";
    private static final String ISSUED_AT = "recruit.issuedAt";
    private final HttpSessionOAuth2AuthorizationRequestRepository delegate =
            new HttpSessionOAuth2AuthorizationRequestRepository();
    private final AuthProperties properties;
    private final LoginRedirectPolicy redirectPolicy;
    private final Clock clock;

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return valid(delegate.loadAuthorizationRequest(request));
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorizationRequest,
            HttpServletRequest request, HttpServletResponse response) {
        if (authorizationRequest == null) {
            delegate.saveAuthorizationRequest(null, request, response);
            return;
        }
        String returnTo = redirectPolicy.validateReturnTo(request.getParameter("returnTo"));
        var saved = OAuth2AuthorizationRequest.from(authorizationRequest).attributes(attributes -> {
            attributes.put(RETURN_TO, returnTo);
            attributes.put(ISSUED_AT, clock.instant());
        }).build();
        delegate.saveAuthorizationRequest(saved, request, response);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,
            HttpServletResponse response) {
        var saved = valid(delegate.removeAuthorizationRequest(request, response));
        if (saved != null) request.setAttribute(RETURN_TO, saved.getAttribute(RETURN_TO));
        return saved;
    }

    private OAuth2AuthorizationRequest valid(OAuth2AuthorizationRequest saved) {
        if (saved == null) return null;
        Instant issuedAt = saved.getAttribute(ISSUED_AT);
        return issuedAt != null && clock.instant().isBefore(issuedAt.plus(properties.authorizationRequestTimeout()))
                ? saved : null;
    }
}
