package com.cotato.recruit.domain.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LoginRedirectPolicyTest {

    private static final URI WEB = URI.create("http://localhost:3000");
    private static final URI LOCAL = URI.create("https://local-recruit.cotato.kr:3000");
    private static final AuthProperties CONFIGURED = new AuthProperties(WEB, LOCAL, Duration.ofMinutes(5));
    private final LoginRedirectPolicy policy = new LoginRedirectPolicy(CONFIGURED, true);

    @Test
    void defaultsToWebAndAllowsConfiguredLocalClientInJwtMode() {
        assertThat(policy.validateClient(null)).isEqualTo("web");
        assertThat(policy.validateClient("web")).isEqualTo("web");
        assertThat(policy.validateClient("local")).isEqualTo("local");
    }

    @Test
    void rejectsLocalWithoutJwtOrApprovedOrigin() {
        var session = new LoginRedirectPolicy(CONFIGURED, false);
        var unconfigured = new LoginRedirectPolicy(new AuthProperties(WEB, null, Duration.ofMinutes(5)), true);
        assertThatThrownBy(() -> session.validateClient("local")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> unconfigured.validateClient("local")).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "LOCAL", " local", "web,local", "https://local-recruit.cotato.kr:3000", "//example.com"})
    void rejectsUnknownClientsEvenWhenLocalIsEnabled(String client) {
        assertThatThrownBy(() -> policy.validateClient(client)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/mypage", "/admin/members", "/recruitments/8/apply?part=backend"})
    void acceptsOnlyFrontendRoutes(String returnTo) {
        assertThat(policy.successUrl("web", returnTo)).isEqualTo(WEB + returnTo);
        assertThat(policy.successUrl("local", returnTo)).isEqualTo(LOCAL + returnTo);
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
        assertThat(policy.successUrl(null, null)).isEqualTo("http://localhost:3000/");
    }

    @Test
    void onlyExplicitLocalClientSelectsTheConfiguredOriginOnFailure() {
        assertThat(policy.failureUrl("local", "OAUTH-001")).isEqualTo(LOCAL + "/login?authError=OAUTH-001");
        assertThat(policy.failureUrl(null, "OAUTH-002")).isEqualTo(WEB + "/login?authError=OAUTH-002");
    }
}
