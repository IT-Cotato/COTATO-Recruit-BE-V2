package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONCE;
import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.support.StubGoogleProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {
        "FRONTEND_BASE_URL=https://recruit.cotato.kr",
        "LOCAL_FRONTEND_BASE_URL=https://local-recruit.cotato.kr:3000"
})
class GoogleLoginRedirectIntegrationTest extends JwtHttpSupport {

    private static final String LOCAL = "https://local-recruit.cotato.kr:3000";
    private static final String WEB = "https://recruit.cotato.kr";

    @Test
    void swaggerOffersLocalOnlyOnLoginStartAndDefaultsToWeb() throws Exception {
        var paths = body(get("/v3/api-docs/auth")).path("paths");
        var login = paths.path("/oauth2/authorization/google").path("get");
        var client = login.at("/parameters/1");
        assertThat(client.path("name").asString()).isEqualTo("client");
        assertThat(client.at("/schema/default").asString()).isEqualTo("web");
        assertThat(client.at("/schema/enum")).isEqualTo(json.readTree("[\"web\",\"local\"]"));
        assertThat(login.path("description").asString()).contains("client=local&returnTo=/mypage");
        var callback = paths.path("/login/oauth2/code/google").at("/get/parameters");
        assertThat(callback.toString()).doesNotContain("\"client\"", "\"returnTo\"");
    }

    @Test
    void localLoginKeepsTheGoogleCallbackFixedAndRestoresOnlyTheSavedTarget() throws Exception {
        String path = "/recruitments/8/apply?part=backend&step=2";
        var authorization = start("client=local&returnTo=" + encode(path));
        var parameters = StubGoogleProvider.query(authorization.getRawQuery());
        assertThat(parameters.get("redirect_uri")).isEqualTo(uri("/login/oauth2/code/google").toString());
        assertThat(parameters.keySet()).doesNotContain("client", "returnTo");
        var callback = completeLogin(authorization, NONE, "&client=web&returnTo=%2Fadmin");
        assertThat(callback.statusCode()).isEqualTo(302);
        assertThat(callback.headers().firstValue("Location")).contains(LOCAL + path);
        assertThat(google.verifiedPkceRequests.get()).isOne();
        assertThat(cookie("RECRUIT_REFRESH").orElseThrow().isHttpOnly()).isTrue();
        assertThat(cookie("RECRUIT_SESSION").isEmpty()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"returnTo=/mypage", "client=web&returnTo=/mypage"})
    void defaultAndExplicitWebIgnoreLocalClientOnCallback(String query) throws Exception {
        var callback = completeLogin(start(query), NONE, "&client=local&returnTo=%2Fadmin");
        assertThat(callback.statusCode()).isEqualTo(302);
        assertThat(callback.headers().firstValue("Location")).contains(WEB + "/mypage");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "client=", "client=LOCAL", "client=https%3A%2F%2Fexample.com",
            "client=web&client=local", "client=local&client=local", "returnTo=/&returnTo=/admin",
            "client=local&returnTo=%2F%2Fexample.com", "client=local&returnTo=%2Fadmin%2F..%2Flogin"
    })
    void rejectsAmbiguousOrUntrustedTargetsBeforeCreatingAnOAuthRequest(String query) throws Exception {
        error(get("/oauth2/authorization/google?" + query), 400, "COMMON-001");
        assertThat(cookie("RECRUIT_SESSION").isEmpty()).isTrue();
        assertThat(google.tokenRequests.get()).isZero();
    }

    @Test
    void cancellationUsesLocalErrorPageOnceAndReplayFallsBackToWeb() throws Exception {
        String state = StubGoogleProvider.query(start("client=local").getRawQuery()).get("state");
        String callback = "/login/oauth2/code/google?error=access_denied&state=" + encode(state)
                + "&client=web&returnTo=/admin";
        var cancelled = get(callback);
        assertThat(cancelled.headers().firstValue("Location")).contains(LOCAL + "/login?authError=OAUTH-001");
        assertThat(get(callback).headers().firstValue("Location")).contains(WEB + "/login?authError=OAUTH-002");
        assertThat(google.tokenRequests.get()).isZero();
        assertThat(cookie("RECRUIT_REFRESH").isEmpty()).isTrue();
    }

    @Test
    void failedIdentityValidationUsesLocalErrorPageWithoutIssuingTokens() throws Exception {
        var callback = completeLogin(start("client=local"), NONCE, "&client=web");
        assertThat(callback.headers().firstValue("Location")).contains(LOCAL + "/login?authError=OAUTH-003");
        assertThat(cookie("RECRUIT_REFRESH").isEmpty()).isTrue();
        assertThat(members.count()).isZero();
    }

    @Test
    void mismatchedStateDoesNotTrustEitherTheStoredOrClaimedLocalClient() throws Exception {
        start("client=local");
        var callback = get("/login/oauth2/code/google?code=unused&state=wrong&client=local");
        assertThat(callback.headers().firstValue("Location")).contains(WEB + "/login?authError=OAUTH-002");
        assertThat(google.tokenRequests.get()).isZero();
        assertThat(cookie("RECRUIT_REFRESH").isEmpty()).isTrue();
    }
}
