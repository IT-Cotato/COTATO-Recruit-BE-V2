package com.cotato.recruit.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.domain.member.repository.MemberRepository;
import com.cotato.recruit.domain.member.service.GoogleProfile;
import com.cotato.recruit.domain.member.service.MemberLoginService;
import com.cotato.recruit.support.MySqlTestConfiguration;
import com.cotato.recruit.support.StubGoogleProvider;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.session.Session;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(MySqlTestConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class GoogleLoginIntegrationTest {

    private static final StubGoogleProvider GOOGLE = new StubGoogleProvider();

    @DynamicPropertySource
    static void productionProxySetting(DynamicPropertyRegistry registry) {
        // 운영 프로필을 활성화하지 않고 실제 프록시 설정 한 항목만 검증한다.
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application-prod.yml"));
        String key = "server.forward-headers-strategy";
        String strategy = yaml.getObject().getProperty(key, "none");
        registry.add(key, () -> strategy);
    }

    @DynamicPropertySource
    static void providerEndpoints(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.client.provider.google.authorization-uri", () -> GOOGLE.url("/authorize"));
        registry.add("spring.security.oauth2.client.provider.google.token-uri", () -> GOOGLE.url("/token"));
        registry.add("spring.security.oauth2.client.provider.google.jwk-set-uri", () -> GOOGLE.url("/jwks"));
        registry.add("spring.security.oauth2.client.provider.google.user-info-uri", () -> GOOGLE.url("/userinfo"));
        registry.add("spring.security.oauth2.client.registration.google.redirect-uri",
                () -> "{baseUrl}/login/oauth2/code/google");
    }

    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired MemberRepository members;
    @Autowired MemberLoginService logins;
    @Autowired JdbcTemplate jdbc;
    @Autowired JdbcIndexedSessionRepository sessions;
    @Autowired OAuth2AuthorizedClientService authorizedClients;
    private CookieManager cookies;
    private HttpClient client;

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM SPRING_SESSION");
        members.deleteAll();
        GOOGLE.reset();
        cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        client = HttpClient.newBuilder().cookieHandler(cookies).followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(10)).build();
    }

    @AfterAll
    static void stopProvider() { GOOGLE.close(); }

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

    @Test
    void untrustedOriginDoesNotReceiveCredentialedCorsAccess() throws Exception {
        var response = logoutPreflight("https://recruit.cotato.kr.example.org");
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    private HttpResponse<String> logoutPreflight(String origin) throws Exception {
        var request = HttpRequest.newBuilder(uri("/api/auth/logout"))
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "X-CSRF-TOKEN")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void swaggerUiExposesSeparatePublicAuthAndMemberDocuments() throws Exception {
        var ui = get("/swagger-ui/index.html");
        assertThat(ui.statusCode()).isEqualTo(200);
        assertThat(ui.body()).contains("swagger-ui");
        var settings = body(get("/v3/api-docs/swagger-config"));
        assertThat(settings.path("urls").toString()).contains("/v3/api-docs/auth", "/v3/api-docs/members");

        var auth = body(get("/v3/api-docs/auth"));
        var paths = auth.path("paths");
        var login = paths.path("/oauth2/authorization/google").path("get");
        assertThat(login.at("/parameters/0/name").asString()).isEqualTo("returnTo");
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

    private java.util.Collection<String> successFields(JsonNode spec, String path, String method) {
        var schema = spec.path("paths").path(path).path(method).at("/responses/200/content/application~1json/schema");
        var envelope = spec.at(schema.path("$ref").asString().substring(1));
        var data = envelope.at("/properties/data/$ref").asString();
        return spec.at(data.substring(1)).path("properties").propertyNames();
    }

    @Test
    void rejectsExternalReturnPathBeforeStartingGoogleLogin() throws Exception {
        var response = get("/oauth2/authorization/google?returnTo=https%3A%2F%2Fother.example.com");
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
        assertThat(GOOGLE.verifiedPkceRequests.get()).isEqualTo(1);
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
        assertThat(GOOGLE.tokenRequests.get()).isZero();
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
    void swaggerLogoutBehindHttpsProxyEndsSession() throws Exception {
        login(StubGoogleProvider.Fault.NONE);
        String authenticatedSession = sessionId();
        String csrf = body(get("/api/auth/csrf")).at("/data/token").asString();

        var rejected = proxiedLogout("https://other.example.org", csrf);
        assertThat(rejected.statusCode()).isEqualTo(403);
        assertThat(rejected.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(200);

        // 외부 HTTPS는 기본 포트 443이고 프록시와 테스트 서버 사이의 연결은 HTTP다.
        var response = proxiedLogout("https://127.0.0.1", csrf);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(body(response).at("/data/loggedOut").asBoolean()).isTrue();
        assertThat(sessions.findById(authenticatedSession)).isNull();
        assertThat(get("/api/auth/me").statusCode()).isEqualTo(401);
    }

    private HttpResponse<String> proxiedLogout(String origin, String csrf) throws Exception {
        var request = HttpRequest.newBuilder(uri("/api/auth/logout"))
                .header("Origin", origin)
                .header("X-Forwarded-Proto", "https")
                .header("X-CSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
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
    void unimplementedAdminApisRemainClosed() throws Exception {
        login(StubGoogleProvider.Fault.NONE);
        var response = get("/api/admin/members");
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(body(response).path("code").asString()).isEqualTo("AUTH-002");
        assertThat(response.headers().firstValue("Location")).isEmpty();
    }

    private URI start() throws Exception {
        var response = get("/oauth2/authorization/google?returnTo=%2Fmypage");
        assertThat(response.statusCode()).isEqualTo(302);
        return URI.create(response.headers().firstValue("Location").orElseThrow());
    }

    private HttpResponse<String> login(StubGoogleProvider.Fault fault) throws Exception {
        URI authorization = start();
        String code = GOOGLE.codeFor(authorization, fault);
        String state = StubGoogleProvider.query(authorization.getRawQuery()).get("state");
        return get("/login/oauth2/code/google?code=" + encode(code) + "&state=" + encode(state));
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String csrf) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path)).header("X-CSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode body(HttpResponse<String> response) { return json.readTree(response.body()); }
    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }
    private String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private String sessionId() {
        String encoded = cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("RECRUIT_SESSION") && !cookie.getValue().isEmpty())
                .findFirst().orElseThrow().getValue();
        return new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
    }
}
