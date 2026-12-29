package com.cotato.recruit.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.member.service.GoogleProfile;
import com.cotato.recruit.support.StubGoogleProvider;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {
        "FRONTEND_BASE_URL=https://recruit.cotato.kr",
        "LOCAL_FRONTEND_BASE_URL=https://local-recruit.cotato.kr:3000"
})
class JwtLocalCorsIntegrationTest extends JwtHttpSupport {

    private static final String LOCAL = "https://local-recruit.cotato.kr:3000";
    private static final String WEB = "https://recruit.cotato.kr";

    @ParameterizedTest
    @CsvSource({
            "/api/auth/csrf, GET, Content-Type",
            "/api/auth/me, GET, Authorization",
            "/api/admin/members, GET, Authorization",
            "/api/admin/members/role-histories, GET, Authorization",
            "/api/admin/members/1/role, PATCH, Authorization",
            "/api/admin/recruitments, POST, X-CSRF-TOKEN",
            "/api/admin/recruitments, GET, Authorization",
            "/api/admin/recruitments/1, GET, Authorization",
            "/api/admin/recruitments/1, PUT, X-CSRF-TOKEN",
            "/api/admin/recruitments/1, DELETE, X-CSRF-TOKEN",
            "/api/admin/recruitments/1/close, POST, X-CSRF-TOKEN",
            "/api/admin/recruitments/1/reopen, POST, X-CSRF-TOKEN",
            "/api/auth/refresh, POST, X-CSRF-TOKEN",
            "/api/auth/logout, POST, X-CSRF-TOKEN"
    })
    void localPreflightAllowsOnlyTheRequestedEndpointMethod(String path, String method, String header) throws Exception {
        var response = preflight(LOCAL, path, method, header);
        assertThat(response.statusCode()).isEqualTo(200);
        assertAllowed(response, LOCAL);
        // 한 경로가 메서드 두 개를 받으면 preflight 응답에는 둘 다 적힌다.
        String allowed = switch (path) {
            case "/api/admin/recruitments" -> "GET,POST";
            case "/api/admin/recruitments/1" -> "GET,PUT,DELETE";
            default -> method;
        };
        assertThat(response.headers().firstValue("Access-Control-Allow-Methods")).contains(allowed);
        assertThat(response.headers().firstValue("Access-Control-Allow-Headers").orElseThrow())
                .containsIgnoringCase(header);
        assertThat(response.headers().firstValue("Access-Control-Max-Age")).contains("3600");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://localhost:3000", "https://localhost:3000",
            "http://local-recruit.cotato.kr:3000", "https://local-recruit.cotato.kr:3001",
            "https://local-recruit.cotato.kr.example.org:3000", "https://other.cotato.kr", "null"})
    void rejectsOtherOrigins(String origin) throws Exception {
        assertDenied(logoutPreflight(origin));
    }

    @ParameterizedTest
    @CsvSource({
            "/api/auth/me, POST, Authorization",
            "/api/auth/refresh, GET, X-CSRF-TOKEN",
            "/api/auth/logout, POST, X-Unapproved",
            "/api/auth/csrf, GET, Authorization",
            "/api/auth/me/extra, GET, Authorization",
            "/api/admin/members, POST, Authorization",
            "/api/admin/members, GET, X-Unapproved",
            "/api/admin/members/role-histories, POST, Authorization",
            "/api/admin/members/role-histories, GET, X-Unapproved",
            "/api/admin/members/role-histories/1, GET, Authorization",
            "/api/admin/members/1, GET, Authorization",
            "/api/admin/members/1/role, PUT, Authorization",
            "/api/admin/recruitments, DELETE, Authorization",
            "/api/admin/recruitments/1, PATCH, Authorization",
            "/api/admin/recruitments/1/close, DELETE, Authorization",
            "/api/admin/recruitments/1/extra, GET, Authorization",
            "/api/admin/members/1/role, PATCH, X-Unapproved",
            "/api/admin/members/1/role/extra, PATCH, X-CSRF-TOKEN",
            "/oauth2/authorization/google, GET, Content-Type"
    })
    void rejectsUnapprovedRoutesMethodsAndHeaders(String path, String method, String header) throws Exception {
        assertDenied(preflight(LOCAL, path, method, header));
    }

    @Test
    void roleChangePreflightAllowsAllThreeRequiredHeadersOnBothOrigins() throws Exception {
        for (String origin : List.of(LOCAL, WEB)) {
            var response = preflight(origin, "/api/admin/members/7/role", "PATCH",
                    "Authorization,Content-Type,X-CSRF-TOKEN");
            assertThat(response.statusCode()).isEqualTo(200);
            assertAllowed(response, origin);
            assertThat(response.headers().firstValue("Access-Control-Allow-Headers").orElseThrow())
                    .containsIgnoringCase("Authorization").containsIgnoringCase("Content-Type")
                    .containsIgnoringCase("X-CSRF-TOKEN");
        }
    }

    @Test
    void localHistoryGetEnforcesAuthenticationAndOperatorAccess() throws Exception {
        var history = uri("/api/admin/members/role-histories?changeType=GRANT_ADMIN");
        var anonymous = sendLocal(HttpRequest.newBuilder(history));
        assertAllowed(anonymous, LOCAL);
        error(anonymous, 401, "AUTH-001");
        login(StubGoogleProvider.Fault.NONE);
        String bearer = "Bearer " + exchange(csrf());
        var denied = sendLocal(HttpRequest.newBuilder(history).header("Authorization", bearer));
        assertAllowed(denied, LOCAL);
        error(denied, 403, "AUTH-002");
        jdbc.update("UPDATE members SET role='ADMIN'");
        var allowed = sendLocal(HttpRequest.newBuilder(history).header("Authorization", bearer));
        assertAllowed(allowed, LOCAL);
        assertThat(allowed.statusCode()).isEqualTo(200);
    }

    @Test
    void localOperatorCanPatchWithBearerAndCsrf() throws Exception {
        login(StubGoogleProvider.Fault.NONE);
        String csrf = csrf();
        String access = exchange(csrf);
        jdbc.update("UPDATE members SET role='ADMIN'");
        long target = logins.login(new GoogleProfile("target", "target@example.test", "회원")).getId();
        var result = sendLocal(HttpRequest.newBuilder(uri("/api/admin/members/" + target + "/role"))
                .header("Authorization", "Bearer " + access)
                .header("X-CSRF-TOKEN", csrf)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"role\":\"ADMIN\",\"expectedRoleVersion\":0}")));
        assertAllowed(result, LOCAL);
        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(body(result).at("/data/changed").asBoolean()).isTrue();
    }

    @Test
    void localMemberListStillRequiresAnOperatorEvenWithAnAllowedOrigin() throws Exception {
        login(StubGoogleProvider.Fault.NONE);
        String access = exchange(csrf());
        var request = HttpRequest.newBuilder(uri("/api/admin/members?role=ADMIN"))
                .header("Authorization", "Bearer " + access);
        var denied = sendLocal(request);
        assertAllowed(denied, LOCAL);
        error(denied, 403, "AUTH-002");
        jdbc.update("UPDATE members SET role='ADMIN'");
        var allowed = sendLocal(HttpRequest.newBuilder(uri("/api/admin/members?role=ADMIN"))
                .header("Authorization", "Bearer " + access));
        assertAllowed(allowed, LOCAL);
        assertThat(allowed.statusCode()).isEqualTo(200);
        assertThat(body(allowed).at("/data/summary/adminCount").asInt()).isOne();
    }

    @Test
    void productionOriginKeepsItsOwnPolicyAndLocalCannotReadOtherRoutes() throws Exception {
        var web = preflight(WEB, ME, "GET", "Authorization");
        assertThat(web.statusCode()).isEqualTo(200);
        assertAllowed(web, WEB);
        var health = client.send(HttpRequest.newBuilder(uri("/actuator/health")).header("Origin", WEB).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(health.statusCode()).isEqualTo(200);
        assertAllowed(health, WEB);
        assertDenied(sendLocal(HttpRequest.newBuilder(uri("/actuator/health"))));
    }

    @Test
    void localRequestsRequireCsrfAndBearerAndCanCompleteTheJwtFlow() throws Exception {
        var callback = completeLogin(start("client=local&returnTo=%2Fmypage"), StubGoogleProvider.Fault.NONE, "");
        assertThat(callback.headers().firstValue("Location")).contains(LOCAL + "/mypage");
        var csrfResponse = sendLocal(HttpRequest.newBuilder(uri("/api/auth/csrf")));
        assertThat(csrfResponse.statusCode()).isEqualTo(200);
        assertAllowed(csrfResponse, LOCAL);
        String csrf = body(csrfResponse).at("/data/token").asString();

        var missingCsrf = sendLocal(HttpRequest.newBuilder(uri(REFRESH)).POST(HttpRequest.BodyPublishers.noBody()));
        assertAllowed(missingCsrf, LOCAL);
        error(missingCsrf, 403, "AUTH-005");
        var anonymous = sendLocal(HttpRequest.newBuilder(uri(ME)));
        assertAllowed(anonymous, LOCAL);
        error(anonymous, 401, "AUTH-001");

        var refresh = localPost(REFRESH, csrf);
        String access = body(refresh).at("/data/accessToken").asString();
        var member = sendLocal(HttpRequest.newBuilder(uri(ME)).header("Authorization", "Bearer " + access));
        assertThat(member.statusCode()).isEqualTo(200);
        assertAllowed(member, LOCAL);
        assertThat(body(localPost(LOGOUT, csrf)).at("/data/loggedOut").asBoolean()).isTrue();
        error(me(access), 401, "AUTH-010");
    }

    private HttpResponse<String> localPost(String path, String csrf) throws Exception {
        var response = sendLocal(HttpRequest.newBuilder(uri(path)).header("X-CSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.noBody()));
        assertThat(response.statusCode()).isEqualTo(200);
        assertAllowed(response, LOCAL);
        return response;
    }

    private HttpResponse<String> sendLocal(HttpRequest.Builder request) throws Exception {
        return client.send(request.header("Origin", LOCAL).build(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertAllowed(HttpResponse<?> response, String origin) {
        assertThat(response.headers().allValues("Access-Control-Allow-Origin")).containsExactly(origin);
        assertThat(response.headers().firstValue("Access-Control-Allow-Credentials")).contains("true");
    }

    private void assertDenied(HttpResponse<?> response) {
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
        assertThat(response.headers().firstValue("Access-Control-Allow-Credentials")).isEmpty();
    }
}
