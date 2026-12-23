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
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

class GoogleAuthorizationRequestRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-21T03:00:00Z");

    @Test
    void restoresBoundReturnPathAndConsumesAuthorizationRequestOnce() {
        var repository = repositoryAt(NOW);
        var initial = new MockHttpServletRequest();
        initial.setParameter("client", "local");
        initial.setParameter("returnTo", "/recruitments/8/apply");
        repository.saveAuthorizationRequest(authorizationRequest(), initial, new MockHttpServletResponse());
        var callback = callback((MockHttpSession) initial.getSession(), "test-state");
        callback.setParameter("client", "web");
        callback.setParameter("returnTo", "/admin");
        assertThat(repository.removeAuthorizationRequest(callback, new MockHttpServletResponse())).isNotNull();
        assertThat(callback.getAttribute(GoogleAuthorizationRequestRepository.CLIENT)).isEqualTo("local");
        assertThat(callback.getAttribute(GoogleAuthorizationRequestRepository.RETURN_TO))
                .isEqualTo("/recruitments/8/apply");
        var replay = callback((MockHttpSession) initial.getSession(), "test-state");
        assertThat(repository.removeAuthorizationRequest(replay, new MockHttpServletResponse())).isNull();
        assertThat(replay.getAttribute(GoogleAuthorizationRequestRepository.CLIENT)).isNull();
    }

    @Test
    void rejectsStateMismatch() {
        var repository = repositoryAt(NOW);
        var initial = new MockHttpServletRequest();
        initial.setParameter("client", "local");
        repository.saveAuthorizationRequest(authorizationRequest(), initial, new MockHttpServletResponse());
        var mismatch = callback((MockHttpSession) initial.getSession(), "other-state");
        assertThat(repository.loadAuthorizationRequest(mismatch)).isNull();
        assertThat(repository.removeAuthorizationRequest(mismatch, new MockHttpServletResponse())).isNull();
        assertThat(mismatch.getAttribute(GoogleAuthorizationRequestRepository.CLIENT)).isNull();
    }

    @Test
    void rejectsCallbackAtExpiryBoundary() {
        var initial = new MockHttpServletRequest();
        initial.setParameter("client", "local");
        repositoryAt(NOW).saveAuthorizationRequest(authorizationRequest(), initial, new MockHttpServletResponse());
        var callback = callback((MockHttpSession) initial.getSession(), "test-state");
        assertThat(repositoryAt(NOW.plusSeconds(299)).loadAuthorizationRequest(callback)).isNotNull();
        assertThat(repositoryAt(NOW.plusSeconds(300))
                .removeAuthorizationRequest(callback, new MockHttpServletResponse())).isNull();
        assertThat(callback.getAttribute(GoogleAuthorizationRequestRepository.CLIENT)).isNull();
        assertThat(callback.getAttribute(GoogleAuthorizationRequestRepository.RETURN_TO)).isNull();
    }

    @Test
    void rejectsLocalRequestIfOriginWasDisabledBeforeCallback() {
        var initial = new MockHttpServletRequest();
        initial.setParameter("client", "local");
        repositoryAt(NOW).saveAuthorizationRequest(authorizationRequest(), initial, new MockHttpServletResponse());
        var callback = callback((MockHttpSession) initial.getSession(), "test-state");
        var disabled = repositoryAt(NOW.plusSeconds(1), null);
        assertThat(disabled.removeAuthorizationRequest(callback, new MockHttpServletResponse())).isNull();
        assertThat(callback.getAttribute(GoogleAuthorizationRequestRepository.CLIENT)).isNull();
        assertThat(callback.getAttribute(GoogleAuthorizationRequestRepository.RETURN_TO)).isNull();
    }

    @Test
    void acceptsAnUnexpiredRequestSavedBeforeClientSelectionWasAdded() {
        var initial = new MockHttpServletRequest();
        var legacy = OAuth2AuthorizationRequest.from(authorizationRequest()).attributes(attributes -> {
            attributes.put("recruit.issuedAt", NOW);
            attributes.put("recruit.returnTo", "/mypage");
        }).build();
        new HttpSessionOAuth2AuthorizationRequestRepository()
                .saveAuthorizationRequest(legacy, initial, new MockHttpServletResponse());
        var callback = callback((MockHttpSession) initial.getSession(), "test-state");
        callback.setParameter("client", "local");
        assertThat(repositoryAt(NOW).removeAuthorizationRequest(callback, new MockHttpServletResponse())).isNotNull();
        assertThat(callback.getAttribute(GoogleAuthorizationRequestRepository.CLIENT)).isNull();
        assertThat(callback.getAttribute(GoogleAuthorizationRequestRepository.RETURN_TO)).isEqualTo("/mypage");
    }

    private GoogleAuthorizationRequestRepository repositoryAt(Instant now) {
        return repositoryAt(now, URI.create("https://local-recruit.cotato.kr:3000"));
    }

    private GoogleAuthorizationRequestRepository repositoryAt(Instant now, URI local) {
        var properties = new AuthProperties(URI.create("http://localhost:3000"), local, Duration.ofMinutes(5));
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
