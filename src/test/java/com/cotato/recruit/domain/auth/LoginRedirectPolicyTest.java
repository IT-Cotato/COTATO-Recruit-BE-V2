package com.cotato.recruit.domain.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LoginRedirectPolicyTest {

    private final LoginRedirectPolicy policy = new LoginRedirectPolicy(
            new AuthProperties(URI.create("http://localhost:3000"), null, Duration.ofMinutes(5)));

    @ParameterizedTest
    @ValueSource(strings = {"/", "/mypage", "/admin/members", "/recruitments/8/apply?part=backend"})
    void acceptsOnlyFrontendRoutes(String returnTo) {
        assertThat(policy.successUrl(returnTo)).isEqualTo("http://localhost:3000" + returnTo);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://example.com", "//example.com", "/\\example.com", "/%2f%2fexample.com",
            "/recruitments/%2e%2e/login", "/recruitments/../login", "/login", "/admin-other",
            "/mypage#fragment", "/admin\r\nLocation: https://example.com"})
    void rejectsUntrustedOrAmbiguousReturnPaths(String returnTo) {
        assertThatThrownBy(() -> policy.validateReturnTo(returnTo)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void absentReturnPathDefaultsToHome() {
        assertThat(policy.successUrl(null)).isEqualTo("http://localhost:3000/");
    }
}
