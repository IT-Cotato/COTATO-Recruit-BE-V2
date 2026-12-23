package com.cotato.recruit.domain.auth.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;

class JwtCookiesTest {

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void refreshUsesOnlyTheRemainingLifetimeAndMatchingRemovalAttributes(boolean secure) {
        Instant now = Instant.parse("2030-01-01T00:00:00Z");
        var cookies = new JwtCookies(Clock.fixed(now, ZoneOffset.UTC), secure);
        var refresh = Jwt.withTokenValue("fixture").header("alg", "RS256")
                .issuedAt(now.minusSeconds(3600)).expiresAt(now.plusSeconds(120)).build();
        var response = new MockHttpServletResponse();
        cookies.writeRefresh(response, refresh);
        cookies.clearRefresh(response);
        var headers = response.getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(headers).hasSize(2);
        assertThat(headers.get(0)).contains("Max-Age=120");
        assertThat(headers.get(1)).contains("Max-Age=0");
        for (String header : headers) {
            assertThat(header).startsWith((secure ? "__Host-" : "") + "RECRUIT_REFRESH=")
                    .contains("Path=/", "HttpOnly", "SameSite=Lax").doesNotContain("Domain=");
            assertThat(header.contains("Secure")).isEqualTo(secure);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void csrfCookieIsHostOnlyAndHttpOnly(boolean secure) {
        var repository = new JwtCookies(Clock.systemUTC(), secure).csrfRepository();
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        var token = repository.generateToken(request);
        repository.saveToken(token, request, response);
        assertThat(token.getHeaderName()).isEqualTo("X-CSRF-TOKEN");
        var cookie = response.getCookie((secure ? "__Host-" : "") + "RECRUIT_CSRF");
        assertThat(cookie != null).isTrue();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getSecure()).isEqualTo(secure);
        assertThat(cookie.getDomain()).isNull();
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
    }
}
