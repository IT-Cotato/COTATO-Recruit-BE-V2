package com.cotato.recruit.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.member.service.GoogleProfile;
import com.cotato.recruit.support.StubGoogleProvider;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.Session;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "LOCAL_FRONTEND_BASE_URL=https://local-recruit.cotato.kr:3000")
class GoogleLoginIntegrationTest extends GoogleHttpSupport {

    @Test
    void anonymousMeReturnsJson401() throws Exception {
        var response = get("/api/auth/me");
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(body(response).path("code").asString()).isEqualTo("AUTH-001");
        assertThat(response.headers().firstValue("Location")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://localhost:3000", "https://recruit.cotato.kr"})
    void frontendCanSendSessionAndCsrfHeader(String origin) throws Exception {
        var response = logoutPreflight(origin);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).contains(origin);
        assertThat(response.headers().firstValue("Access-Control-Allow-Credentials")).contains("true");
        assertThat(response.headers().firstValue("Access-Control-Allow-Headers").orElseThrow())
                .containsIgnoringCase("X-CSRF-TOKEN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://recruit.cotato.kr.example.org", "https://local-recruit.cotato.kr:3000"})
    void sessionModeDoesNotTrustOtherOriginsOrTheJwtLocalOrigin(String origin) throws Exception {
        var response = logoutPreflight(origin);
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    @Test
    void swaggerUiExposesSeparatePublicAuthAndMemberDocuments() throws Exception {
        var ui = get("/swagger-ui/index.html");
        assertThat(ui.statusCode()).isEqualTo(200);
        assertThat(ui.body()).contains("swagger-ui");
        var settings = body(get("/v3/api-docs/swagger-config"));
        assertThat(settings.path("urls").toString()).contains("/v3/api-docs/auth", "/v3/api-docs/members");
        assertThat(settings.path("urls").toString()).contains("/v3/api-docs/admin-members");
        var adminPaths = body(get("/v3/api-docs/admin-members")).path("paths");
        var admin = adminPaths.path("/api/admin/members").path("get");
        assertThat(admin.at("/security/0/sessionCookie").isArray()).isTrue();
        assertThat(admin.path("responses").has("503")).isFalse();
        var history = adminPaths.path("/api/admin/members/role-histories").path("get");
        assertThat(history.at("/security/0/sessionCookie").isArray()).isTrue();
        assertThat(history.path("responses").has("503")).isFalse();
        var patch = adminPaths.path("/api/admin/members/{memberId}/role").path("patch");
        assertThat(patch.at("/security/0/sessionCookie").isArray()).isTrue();
        assertThat(patch.path("responses").has("503")).isFalse();
        assertThat(patch.path("parameters").values()).extracting(p -> p.path("name").asString())
                .containsExactlyInAnyOrder("X-CSRF-TOKEN", "memberId");

        var auth = body(get("/v3/api-docs/auth"));
        var paths = auth.path("paths");
        var login = paths.path("/oauth2/authorization/google").path("get");
        assertThat(login.at("/parameters/0/name").asString()).isEqualTo("returnTo");
        assertThat(login.at("/parameters/1/name").asString()).isEqualTo("client");
        assertThat(login.at("/parameters/1/schema/enum")).isEqualTo(json.readTree("[\"web\"]"));
        assertThat(login.path("description").asString()).doesNotContain("client=local");
        assertThat(login.at("/responses/302/headers/Location").isObject()).isTrue();
        assertThat(login.at("/responses/400/content/application~1json/example/code").asString()).isEqualTo("COMMON-001");
        assertThat(paths.path("/login/oauth2/code/google").at("/get/responses/302").isObject()).isTrue();
        assertThat(paths.has("/api/auth/me")).isFalse();
        assertThat(paths.path("/api/auth/csrf").path("get").path("parameters").isEmpty()).isTrue();
        assertThat(successFields(auth, "/api/auth/csrf", "get")).contains("headerName", "token");
        assertThat(successFields(auth, "/api/auth/logout", "post")).contains("loggedOut");
        var logout = paths.path("/api/auth/logout").path("post");
        assertThat(logout.at("/parameters/0/name").asString()).isEqualTo("X-CSRF-TOKEN");
        assertThat(logout.at("/responses/403/content/application~1json/example/code").asString()).isEqualTo("AUTH-005");

        var member = body(get("/v3/api-docs/members"));
        assertThat(member.path("paths").has("/api/auth/logout")).isFalse();
        assertThat(member.path("paths").has("/oauth2/authorization/google")).isFalse();
        var me = member.path("paths").path("/api/auth/me").path("get");
        assertThat(me.path("responses").propertyNames()).contains("200", "401", "403");
        assertThat(me.path("parameters").isEmpty()).isTrue();
        assertThat(me.at("/security/0/sessionCookie").isArray()).isTrue();
        assertThat(member.at("/components/securitySchemes/sessionCookie/name").asString()).isEqualTo("RECRUIT_SESSION");
        assertThat(successFields(member, "/api/auth/me", "get")).contains("memberId", "role", "status");

        var all = body(get("/v3/api-docs"));
        assertThat(all.path("paths").propertyNames()).containsAll(paths.propertyNames()).contains("/api/auth/me");
        assertThat(all.at("/servers/0/url").asString()).isEqualTo("/");
    }

    @ParameterizedTest
    @ValueSource(strings = {"returnTo=https%3A%2F%2Fother.example.com", "client=local"})
    void sessionModeRejectsExternalReturnPathAndLocalClientBeforeGoogleLogin(String query) throws Exception {
        var response = get("/oauth2/authorization/google?" + query);
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(body(response).path("code").asString()).isEqualTo("COMMON-001");
        assertThat(response.headers().firstValue("Location")).isEmpty();
    }

    @Test
    void authorizationUsesStateNonceAndS256Pkce() throws Exception {
        var parameters = StubGoogleProvider.query(start().getRawQuery());
        assertThat(parameters.get("state")).isNotBlank();
        assertThat(parameters.get("nonce")).isNotBlank();
        assertThat(parameters.get("code_challenge")).isNotBlank();
        assertThat(parameters.get("code_challenge_method")).isEqualTo("S256");
        assertThat(parameters.get("scope").split(" ")).contains("openid", "email", "profile");
    }

    @Test
    void loginCreatesMemberChangesSessionIdAndPersistsOnlyInternalPrincipal() throws Exception {
        get("/api/auth/csrf");
        String before = sessionId();
        var callback = login(StubGoogleProvider.Fault.NONE);
        assertThat(callback.statusCode()).isEqualTo(302);
        assertThat(callback.headers().firstValue("Location")).contains("http://localhost:3000/mypage");
        String after = sessionId();
        assertThat(after.equals(before)).isFalse();
        String cookieHeaders = callback.headers().allValues("Set-Cookie").toString();
        assertThat(cookieHeaders.contains("HttpOnly")).isTrue();
        assertThat(cookieHeaders.contains("SameSite=Lax")).isTrue();
        Session session = sessions.findById(after);
        assertThat(session).isNotNull();
        assertThat(session.getMaxInactiveInterval()).isEqualTo(Duration.ofMinutes(60));
        SecurityContext context = session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(context.getAuthentication().getPrincipal() instanceof MemberPrincipal).isTrue();
        assertThat(context.getAuthentication().getCredentials()).isNull();
        assertThat(context.getAuthentication().getAuthorities()).isEmpty();
        OAuth2AuthorizedClient authorizedClient = authorizedClients.loadAuthorizedClient("google", "test-google-subject");
        assertThat(authorizedClient).isNull();
        var response = get("/api/auth/me");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(body(response).path("data").path("role").asString()).isEqualTo("MEMBER");
        assertThat(members.count()).isEqualTo(1);
        assertThat(google.verifiedPkceRequests.get()).isEqualTo(1);
    }

    @Test
    void existingMasterKeepsRoleAndRefreshesProfile() throws Exception {
        var member = logins.login(new GoogleProfile("test-google-subject", "old@example.com", "old"));
        jdbc.update("UPDATE members SET role='MASTER', version=version+1 WHERE id=?", member.getId());
        assertThat(login(StubGoogleProvider.Fault.NONE).statusCode()).isEqualTo(302);
        var me = body(get("/api/auth/me")).path("data");
        assertThat(me.path("role").asString()).isEqualTo("MASTER");
        assertThat(me.path("email").asString()).isEqualTo("member@example.com");
        assertThat(members.count()).isEqualTo(1);
    }

    @Test
    void stateMismatchNeverCallsTheTokenEndpoint() throws Exception {
        start();
        var response = get("/login/oauth2/code/google?code=unused&state=wrong-state");
        assertThat(response.headers().firstValue("Location"))
                .contains("http://localhost:3000/login?authError=OAUTH-002");
        assertThat(google.tokenRequests.get()).isZero();
        assertThat(members.count()).isZero();
    }

    @ParameterizedTest
    @EnumSource(value = StubGoogleProvider.Fault.class, names = "NONE", mode = EnumSource.Mode.EXCLUDE)
    void invalidIdentityNeverCreatesAMember(StubGoogleProvider.Fault fault) throws Exception {
        var response = login(fault);
        assertThat(response.headers().firstValue("Location"))
                .contains("http://localhost:3000/login?authError=OAUTH-003");
        assertThat(members.count()).isZero();
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
    }

    @Test
    void cancellationReturnsOnlyThePublicErrorCode() throws Exception {
        String state = StubGoogleProvider.query(start().getRawQuery()).get("state");
        var response = get("/login/oauth2/code/google?error=access_denied&state=" + state);
        assertThat(response.headers().firstValue("Location"))
                .contains("http://localhost:3000/login?authError=OAUTH-001");
        assertThat(members.count()).isZero();
    }

    @Test
    void blockedMemberCannotLoginAndProfileUpdateIsRolledBack() throws Exception {
        var member = logins.login(new GoogleProfile("test-google-subject", "old@example.com", "old"));
        jdbc.update("UPDATE members SET status='BLOCKED', version=version+1 WHERE id=?", member.getId());
        var response = login(StubGoogleProvider.Fault.NONE);
        assertThat(response.headers().firstValue("Location"))
                .contains("http://localhost:3000/login?authError=AUTH-004");
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
        assertThat(members.findById(member.getId()).orElseThrow().getEmail()).isEqualTo("old@example.com");
    }

    @Test
    void meReadsCurrentRoleAndStatusInsteadOfSessionSnapshots() throws Exception {
        login(StubGoogleProvider.Fault.NONE);
        jdbc.update("UPDATE members SET role='ADMIN', version=version+1");
        assertThat(body(get("/api/auth/me")).path("data").path("role").asString()).isEqualTo("ADMIN");
        jdbc.update("UPDATE members SET status='BLOCKED', version=version+1");
        var blocked = get("/api/auth/me");
        assertThat(blocked.statusCode()).isEqualTo(403);
        assertThat(body(blocked).path("code").asString()).isEqualTo("AUTH-004");
    }

    @Test
    void logoutRequiresFreshCsrfAndDeletesTheSession() throws Exception {
        String oldCsrf = body(get("/api/auth/csrf")).path("data").path("token").asString();
        login(StubGoogleProvider.Fault.NONE);
        String authenticatedSession = sessionId();
        var rejected = post("/api/auth/logout", oldCsrf);
        assertThat(rejected.statusCode()).isEqualTo(403);
        assertThat(body(rejected).path("code").asString()).isEqualTo("AUTH-005");
        var csrf = get("/api/auth/csrf");
        assertThat(csrf.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        var logout = post("/api/auth/logout", body(csrf).path("data").path("token").asString());
        assertThat(logout.statusCode()).isEqualTo(200);
        assertThat(body(logout).path("data").path("loggedOut").asBoolean()).isTrue();
        assertThat(sessions.findById(authenticatedSession)).isNull();
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
    }

    @Test
    void expiredSessionCannotReadMe() throws Exception {
        login(StubGoogleProvider.Fault.NONE);
        long expiry = System.currentTimeMillis() - 1000;
        // 조회 시 MapSession이 lastAccess + maxInactive로 만료를 판정하므로 일관된 행을 구성한다.
        jdbc.update("""
                UPDATE SPRING_SESSION
                SET LAST_ACCESS_TIME = ? - MAX_INACTIVE_INTERVAL * 1000, EXPIRY_TIME = ?
                WHERE SESSION_ID = ?
                """, expiry, expiry, sessionId());
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
    }

    @Test
    void sessionMemberListUsesCurrentPermissionsAndOtherAdminRoutesRemainClosed() throws Exception {
        login(StubGoogleProvider.Fault.NONE);
        var response = get("/api/admin/members");
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(body(response).path("code").asString()).isEqualTo("AUTH-002");
        assertThat(response.headers().firstValue("Location")).isEmpty();
        jdbc.update("UPDATE members SET role='ADMIN'");
        assertThat(get("/api/admin/members").statusCode()).isEqualTo(200);
        assertThat(get("/api/admin/members/1").statusCode()).isEqualTo(403);
        jdbc.update("UPDATE members SET role='MEMBER'");
        assertThat(get("/api/admin/members").statusCode()).isEqualTo(403);
        jdbc.update("UPDATE members SET role='MASTER', status='BLOCKED'");
        assertThat(body(get("/api/admin/members")).path("code").asString()).isEqualTo("AUTH-004");
    }

    @Test
    void sessionHistoryReadsTheCurrentRoleAndDoesNotAuthorizeByActorFilter() throws Exception {
        String path = "/api/admin/members/role-histories";
        assertThat(get(path).statusCode()).isEqualTo(401);
        login(StubGoogleProvider.Fault.NONE);
        assertThat(get(path + "?actorMemberId=1").statusCode()).isEqualTo(403);
        jdbc.update("UPDATE members SET role='ADMIN'");
        var allowed = get(path);
        assertThat(allowed.statusCode()).isEqualTo(200);
        assertThat(body(allowed).at("/data/content").isEmpty()).isTrue();
        jdbc.update("UPDATE members SET role='MEMBER'");
        assertThat(get(path).statusCode()).isEqualTo(403);
        jdbc.update("UPDATE members SET role='MASTER', status='BLOCKED'");
        assertThat(body(get(path)).path("code").asString()).isEqualTo("AUTH-004");
    }

    @Test
    void sessionRoleChangesRequireCsrfAndTheCurrentOperatorRole() throws Exception {
        login(StubGoogleProvider.Fault.NONE);
        long actor = members.findAll().get(0).getId();
        long target = logins.login(new GoogleProfile("target", "target@example.test", "회원")).getId();
        String csrf = body(get("/api/auth/csrf")).at("/data/token").asString();
        String grant = "{\"role\":\"ADMIN\",\"expectedRoleVersion\":0}";
        jdbc.update("UPDATE members SET role='ADMIN' WHERE id=?", actor);
        var denied = patchRole(target, grant, null, null);
        assertThat(denied.statusCode()).isEqualTo(403);
        assertThat(body(denied).path("code").asString()).isEqualTo("AUTH-005");
        var result = patchRole(target, grant, csrf, null);
        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(body(result).at("/data/role").asString()).isEqualTo("ADMIN");
        jdbc.update("UPDATE members SET role='MEMBER' WHERE id=?", actor);
        var demoted = patchRole(target, "{\"role\":\"MEMBER\",\"expectedRoleVersion\":1}", csrf, null);
        assertThat(demoted.statusCode()).isEqualTo(403);
        assertThat(body(demoted).path("code").asString()).isEqualTo("AUTH-002");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM member_role_histories", Long.class)).isOne();
    }

    private String sessionId() {
        String encoded = cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("RECRUIT_SESSION") && !cookie.getValue().isEmpty())
                .findFirst().orElseThrow().getValue();
        return new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
    }
}
