package com.cotato.recruit.domain.auth.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.auth.AuthProperties;
import com.cotato.recruit.domain.auth.LoginRedirectPolicy;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

class GoogleAuthorizationRequestRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-21T03:00:00Z");

    @Test
    void restoresBoundReturnPathAndConsumesAuthorizationRequestOnce() {
        var repository = repositoryAt(NOW);
        var initial = new MockHttpServletRequest();
        initial.setParameter("returnTo", "/recruitments/8/apply");
        repository.saveAuthorizationRequest(authorizationRequest(), initial, new MockHttpServletResponse());
        var callback = callback((MockHttpSession) initial.getSession(), "test-state");
        assertThat(repository.removeAuthorizationRequest(callback, new MockHttpServletResponse())).isNotNull();
        assertThat(callback.getAttribute(GoogleAuthorizationRequestRepository.RETURN_TO))
                .isEqualTo("/recruitments/8/apply");
        assertThat(repository.loadAuthorizationRequest(callback)).isNull();
    }

    @Test
    void rejectsStateMismatch() {
        var repository = repositoryAt(NOW);
        var initial = new MockHttpServletRequest();
        repository.saveAuthorizationRequest(authorizationRequest(), initial, new MockHttpServletResponse());
        assertThat(repository.loadAuthorizationRequest(callback((MockHttpSession) initial.getSession(), "other-state")))
                .isNull();
    }

    @Test
    void rejectsCallbackAtExpiryBoundary() {
        var initial = new MockHttpServletRequest();
        repositoryAt(NOW).saveAuthorizationRequest(authorizationRequest(), initial, new MockHttpServletResponse());
        var callback = callback((MockHttpSession) initial.getSession(), "test-state");
        assertThat(repositoryAt(NOW.plusSeconds(300))
                .removeAuthorizationRequest(callback, new MockHttpServletResponse())).isNull();
        assertThat(callback.getAttribute(GoogleAuthorizationRequestRepository.RETURN_TO)).isNull();
    }

    private GoogleAuthorizationRequestRepository repositoryAt(Instant now) {
        var properties = new AuthProperties(URI.create("http://localhost:3000"), null, Duration.ofMinutes(5));
        return new GoogleAuthorizationRequestRepository(properties, new LoginRedirectPolicy(properties, true),
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private OAuth2AuthorizationRequest authorizationRequest() {
        return OAuth2AuthorizationRequest.authorizationCode().authorizationUri("https://accounts.google.com/auth")
                .clientId("test-client").redirectUri("http://localhost:8080/login/oauth2/code/google")
                .state("test-state").build();
    }

    private MockHttpServletRequest callback(MockHttpSession session, String state) {
        var request = new MockHttpServletRequest();
        request.setSession(session);
        request.setParameter("state", state);
        return request;
    }
}
