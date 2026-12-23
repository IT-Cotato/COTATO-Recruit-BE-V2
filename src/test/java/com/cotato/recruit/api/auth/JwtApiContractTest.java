package com.cotato.recruit.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.support.StubGoogleProvider;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "LOCAL_FRONTEND_BASE_URL=")
class JwtApiContractTest extends JwtHttpSupport {

    @DynamicPropertySource
    static void forwardedHeaders(DynamicPropertyRegistry registry) {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application-prod.yml"));
        String key = "server.forward-headers-strategy";
        String strategy = yaml.getObject().getProperty(key, "none");
        registry.add(key, () -> strategy);
    }

    @Test
    void swaggerGroupsDescribeRefreshCookiesAndBearerWithoutSessionAuth() throws Exception {
        var auth = body(get("/v3/api-docs/auth"));
        var member = body(get("/v3/api-docs/members"));
        var all = body(get("/v3/api-docs"));
        assertThat(auth.path("paths").has(ME)).isFalse();
        assertThat(member.path("paths").has(REFRESH)).isFalse();
        assertThat(member.path("paths").has(LOGOUT)).isFalse();
        for (var spec : List.of(auth, all)) {
            var login = spec.path("paths").path("/oauth2/authorization/google").path("get");
            assertThat(login.at("/parameters/1/schema/enum")).isEqualTo(json.readTree("[\"web\"]"));
            assertThat(login.path("description").asString()).doesNotContain("client=local");
            assertThat(spec.at("/components/securitySchemes/refreshCookie/name").asString())
                    .isEqualTo("RECRUIT_REFRESH");
            assertThat(spec.path("paths").path("/login/oauth2/code/google").at("/get/description").asString())
                    .contains("HttpOnly", "AUTH-011");
            for (String path : List.of(REFRESH, LOGOUT)) {
                var op = spec.path("paths").path(path).path("post");
                assertThat(op.at("/security/0/refreshCookie").isArray()).isTrue();
                assertThat(op.at("/parameters/0/name").asString()).isEqualTo("X-CSRF-TOKEN");
                assertThat(op.at("/parameters/0/required").asBoolean()).isTrue();
                assertThat(op.path("responses").propertyNames()).contains("200", "401", "403", "503");
            }
            assertThat(successFields(spec, REFRESH, "post"))
                    .containsExactlyInAnyOrder("accessToken", "tokenType", "expiresIn", "member");
            assertThat(spec.at("/components/schemas/MyInfoResponse/properties").propertyNames())
                    .containsExactlyInAnyOrder("memberId", "displayName", "email", "role", "status", "version", "createdAt");
            assertThat(successFields(spec, LOGOUT, "post")).contains("loggedOut");
        }
        for (var spec : List.of(member, all)) {
            assertThat(spec.at("/components/securitySchemes/bearerAuth/scheme").asString()).isEqualTo("bearer");
            assertThat(spec.at("/components/securitySchemes").has("sessionCookie")).isFalse();
            var me = spec.path("paths").path(ME).path("get");
            assertThat(me.at("/security/0/bearerAuth").isArray()).isTrue();
            assertThat(me.at("/responses/401/description").asString()).contains("AUTH-006", "AUTH-010");
            assertThat(me.at("/responses/503").isObject()).isTrue();
        }
    }

    @Test
    void adminMemberOperationsHaveTheirOwnBearerDocumentAndAppearInTheCompleteSpec() throws Exception {
        String path = "/api/admin/members";
        String rolePath = path + "/{memberId}/role";
        String historyPath = path + "/role-histories";
        var admin = body(get("/v3/api-docs/admin-members"));
        assertThat(admin.path("paths").propertyNames()).containsExactlyInAnyOrder(path, rolePath, historyPath);
        for (String other : List.of("auth", "members")) {
            assertThat(body(get("/v3/api-docs/" + other)).path("paths").propertyNames())
                    .doesNotContain(path, rolePath, historyPath);
        }
        for (var spec : List.of(admin, body(get("/v3/api-docs")))) {
            var op = spec.path("paths").path(path).path("get");
            assertThat(op.at("/security/0/bearerAuth").isArray()).isTrue();
            assertThat(op.path("responses").propertyNames()).contains("200", "400", "401", "403", "503");
            assertThat(op.path("parameters").values()).extracting(p -> p.path("name").asString())
                    .containsExactlyInAnyOrder("role", "keyword", "page", "size");
            assertThat(successFields(spec, path, "get")).containsExactlyInAnyOrder(
                    "summary", "content", "page", "size", "totalElements", "totalPages");
            assertThat(spec.at("/components/schemas/AdminMemberListItem/properties").propertyNames())
                    .containsExactlyInAnyOrder("memberId", "displayName", "email", "createdAt", "role", "roleVersion");

            var history = spec.path("paths").path(historyPath).path("get");
            assertThat(history.at("/security/0/bearerAuth").isArray()).isTrue();
            assertThat(history.path("responses").propertyNames()).contains("200", "400", "401", "403", "503");
            assertThat(history.at("/responses/503/content/application~1json/example/method").asString()).isEqualTo("GET");
            assertThat(history.path("parameters").values()).extracting(p -> p.path("name").asString())
                    .containsExactlyInAnyOrder("targetMemberId", "actorMemberId", "changeType", "page", "size");
            assertThat(successFields(spec, historyPath, "get")).containsExactlyInAnyOrder(
                    "content", "page", "size", "totalElements", "totalPages");
            assertThat(spec.at("/components/schemas/AdminMemberRoleHistoryItem/properties").propertyNames())
                    .containsExactlyInAnyOrder("historyId", "targetMemberId", "targetDisplayName", "actorType",
                            "actorMemberId", "actorDisplayName", "previousRole", "newRole", "changeType", "roleVersion", "createdAt");

            var patch = spec.path("paths").path(rolePath).path("patch");
            assertThat(patch.at("/security/0/bearerAuth").isArray()).isTrue();
            assertThat(patch.path("parameters").values()).anySatisfy(header -> {
                assertThat(header.path("name").asString()).isEqualTo("X-CSRF-TOKEN");
                assertThat(header.path("in").asString()).isEqualTo("header");
                assertThat(header.path("required").asBoolean()).isTrue();
            });
            assertThat(patch.path("responses").propertyNames()).contains("200", "400", "401", "403", "404", "409", "503");
            assertThat(patch.at("/responses/503/content/application~1json/example/method").asString()).isEqualTo("PATCH");
            assertThat(successFields(spec, rolePath, "patch")).containsExactlyInAnyOrder(
                    "memberId", "previousRole", "role", "roleVersion", "changed");
            var request = spec.at("/components/schemas/ChangeMemberRoleRequest");
            assertThat(request.path("required").values()).extracting(p -> p.asString())
                    .containsExactlyInAnyOrder("role", "expectedRoleVersion");
            assertThat(request.at("/properties/role/enum").values()).extracting(p -> p.asString())
                    .containsExactlyInAnyOrder("MEMBER", "ADMIN");
        }
    }

    @Test
    void disabledLocalOriginRejectsLocalLoginBeforeRedirectingToGoogle() throws Exception {
        error(get("/oauth2/authorization/google?client=local"), 400, "COMMON-001");
    }

    @Test
    void onlyConfiguredFrontendGetsCredentialedCorsAndAuthorizationPreflight() throws Exception {
        String frontend = "http://localhost:3000";
        for (String path : List.of(REFRESH, ME)) {
            String method = path.equals(ME) ? "GET" : "POST";
            String header = path.equals(ME) ? "Authorization" : "X-CSRF-TOKEN";
            var result = preflight(frontend, path, method, header);
            assertThat(result.statusCode()).isEqualTo(200);
            assertThat(result.headers().firstValue("Access-Control-Allow-Origin")).contains(frontend);
            assertThat(result.headers().firstValue("Access-Control-Allow-Credentials")).contains("true");
            assertThat(result.headers().firstValue("Access-Control-Allow-Headers").orElseThrow())
                    .containsIgnoringCase(header);
        }
        assertThat(logoutPreflight("https://recruit.cotato.kr").statusCode()).isEqualTo(403);
        assertThat(logoutPreflight("https://local-recruit.cotato.kr:3000").statusCode()).isEqualTo(403);
        assertThat(preflight("https://local-recruit.cotato.kr:3000", "/api/admin/members", "GET", "Authorization")
                .statusCode()).isEqualTo(403);
        assertThat(preflight("https://local-recruit.cotato.kr:3000", "/api/admin/members/role-histories",
                "GET", "Authorization").statusCode()).isEqualTo(403);
        assertThat(preflight("https://local-recruit.cotato.kr:3000", "/api/admin/members/1/role", "PATCH", "Authorization")
                .statusCode()).isEqualTo(403);
        assertThat(logoutPreflight("https://example.org").statusCode()).isEqualTo(403);
    }

    @Test
    void sameOriginSwaggerCanRotateAndLogoutWithCsrf() throws Exception {
        login(StubGoogleProvider.Fault.NONE);
        String csrf = csrf();
        for (String path : List.of(REFRESH, LOGOUT)) {
            var request = HttpRequest.newBuilder(uri(path)).header("Origin", uri("").toString())
                    .header("X-CSRF-TOKEN", csrf).POST(HttpRequest.BodyPublishers.noBody()).build();
            assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);
        }
    }

    @Test
    void swaggerBehindAnHttpsProxyCanRotateAndLogout() throws Exception {
        login(StubGoogleProvider.Fault.NONE);
        String csrf = csrf();
        for (String path : List.of(REFRESH, LOGOUT)) {
            var request = HttpRequest.newBuilder(uri(path))
                    .header("Origin", "https://recruit-api.cotato.kr")
                    .header("X-Forwarded-Host", "recruit-api.cotato.kr")
                    .header("X-Forwarded-Proto", "https")
                    .header("X-Forwarded-Port", "443")
                    .header("X-CSRF-TOKEN", csrf)
                    .POST(HttpRequest.BodyPublishers.noBody()).build();
            assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);
        }
    }
}
