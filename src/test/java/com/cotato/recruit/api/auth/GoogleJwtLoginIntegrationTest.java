package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.auth.jwt.JwtTestKeys;
import com.cotato.recruit.domain.auth.security.MemberPrincipal;
import com.cotato.recruit.support.StubGoogleProvider;
import java.net.HttpCookie;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.Session;

class GoogleJwtLoginIntegrationTest extends JwtHttpSupport {

    @Test
    void timestampsAreKoreanButJoinedAtMatchesRawUtcOnRefreshAndMe() throws Exception {
        assertThat(ZoneId.systemDefault().normalized()).isEqualTo(ZoneOffset.UTC);
        Instant start = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        var unauthorized = get(ME);
        error(unauthorized, 401, "AUTH-001");
        assertKoreanTimestamp(unauthorized, start);

        assertThat(login(NONE).statusCode()).isEqualTo(302);
        String raw = jdbc.queryForObject("SELECT CAST(created_at AS CHAR) FROM members", String.class);
        Instant joinedAt = LocalDateTime.parse(raw.replace(' ', 'T')).toInstant(ZoneOffset.UTC);
        assertThat(joinedAt).isBetween(start, Instant.now());

        String csrf = csrf();
        var refresh = post(REFRESH, csrf);
        assertThat(refresh.statusCode()).isEqualTo(200);
        assertKoreanTimestamp(refresh, start);
        var data = body(refresh).path("data");
        var profile = me(data.path("accessToken").asString());
        assertThat(profile.statusCode()).isEqualTo(200);
        assertKoreanTimestamp(profile, start);
        String createdAt = data.at("/member/createdAt").asString();
        assertThat(createdAt).endsWith("Z").isEqualTo(body(profile).at("/data/createdAt").asString());
        assertThat(Instant.parse(createdAt)).isEqualTo(joinedAt);
        assertThat(post(LOGOUT, csrf).statusCode()).isEqualTo(200);
    }

    private void assertKoreanTimestamp(HttpResponse<String> response, Instant start) {
        LocalDateTime displayed = LocalDateTime.parse(body(response).path("timestamp").asString(),
                DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss"));
        assertThat(displayed.toInstant(ZoneOffset.ofHours(9))).isBetween(start, Instant.now());
    }

    @Test
    void readingMyProfileDoesNotResetCsrf() throws Exception {
        login(NONE);
        String csrf = csrf();
        String before = cookie("RECRUIT_CSRF").orElseThrow().getValue();
        String access = exchange(csrf);
        boolean exchanged = cookie("RECRUIT_CSRF").map(c -> before.equals(c.getValue())).orElse(false);
        var response = me(access);
        boolean same = cookie("RECRUIT_CSRF").map(c -> before.equals(c.getValue())).orElse(false);
        boolean written = response.headers().allValues("Set-Cookie").stream().anyMatch(h -> h.startsWith("RECRUIT_CSRF="));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(exchanged).isTrue();
        assertThat(same).isTrue();
        assertThat(written).isFalse();
        assertThat(post(LOGOUT, csrf).statusCode()).isEqualTo(200);
    }

    @Test
    void googleLoginRotatesTheHttpOnlyCookieAndLogoutRevokesTheAccess() throws Exception {
        var callback = login(NONE);
        assertThat(callback.statusCode()).isEqualTo(302);
        assertThat(callback.headers().firstValue("Location").orElseThrow().equals("http://localhost:3000/mypage")).isTrue();
        assertThat(google.verifiedPkceRequests.get()).isOne();
        assertThat(authorizedClients.loadAuthorizedClient("google", "test-google-subject") == null).isTrue();
        var first = cookie("RECRUIT_REFRESH").orElseThrow();
        assertThat(first.isHttpOnly()).isTrue();
        assertThat(cookie("RECRUIT_SESSION").isEmpty()).isTrue();
        int afterCallback = sessionCount();
        int authRequests = jdbc.queryForObject("""
                SELECT COUNT(*) FROM SPRING_SESSION_ATTRIBUTES
                WHERE ATTRIBUTE_NAME LIKE '%AUTHORIZATION_REQUEST%'
                """, Integer.class);
        error(get(ME), 401, "AUTH-001");

        String csrf = csrf();
        var response = post(REFRESH, csrf);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        var data = body(response).path("data");
        assertThat(data.propertyNames()).containsExactlyInAnyOrder("accessToken", "tokenType", "expiresIn", "member");
        assertThat(data.path("member").propertyNames()).containsExactlyInAnyOrder(
                "memberId", "displayName", "email", "role", "status", "version", "createdAt");
        assertThat(data.path("tokenType").asString()).isEqualTo("Bearer");
        assertThat(data.path("expiresIn").asLong()).isEqualTo(900);
        String access = data.path("accessToken").asString();
        var second = cookie("RECRUIT_REFRESH").orElseThrow();
        assertThat(second.getValue().equals(first.getValue())).isFalse();
        assertThat(response.body().contains(second.getValue())).isFalse();
        assertThat(second.getMaxAge()).isLessThanOrEqualTo(first.getMaxAge());
        var info = body(me(access)).path("data");
        assertThat(info.path("role").asString()).isEqualTo("MEMBER");
        assertThat(data.path("member").equals(info)).isTrue();
        int afterMe = sessionCount();
        assertThat(members.count()).isOne();

        var logout = post(LOGOUT, csrf);
        assertThat(logout.statusCode()).isEqualTo(200);
        assertThat(body(logout).at("/data/loggedOut").asBoolean()).isTrue();
        assertThat(cookie("RECRUIT_REFRESH").isEmpty()).isTrue();
        assertThat(cookie("RECRUIT_CSRF").isEmpty()).isTrue();
        error(me(access), 401, "AUTH-010");
        assertThat(afterCallback).isZero();
        assertThat(authRequests).isZero();
        assertThat(afterMe).isZero();
        assertThat(sessionCount()).isZero();
    }

    private int sessionCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM SPRING_SESSION", Integer.class);
    }

    @Test
    void replayClearsTheCookieAndInvalidatesTheLatestAccess() throws Exception {
        login(NONE);
        String old = cookie("RECRUIT_REFRESH").orElseThrow().getValue();
        String csrf = csrf();
        String access = exchange(csrf);
        cookie("RECRUIT_REFRESH").orElseThrow().setValue(old);
        error(post(REFRESH, csrf), 401, "AUTH-009");
        assertThat(cookie("RECRUIT_REFRESH").isEmpty()).isTrue();
        error(me(access), 401, "AUTH-010");
    }

    @Test
    void staleOrMissingCsrfDoesNotConsumeTheRefreshOrLogOut() throws Exception {
        String old = csrf();
        login(NONE);
        error(post(REFRESH, old), 403, "AUTH-005");
        var missing = HttpRequest.newBuilder(uri(REFRESH)).POST(HttpRequest.BodyPublishers.noBody()).build();
        error(client.send(missing, HttpResponse.BodyHandlers.ofString()), 403, "AUTH-005");
        String csrf = csrf();
        String access = exchange(csrf);
        error(post(LOGOUT, "invalid"), 403, "AUTH-005");
        assertThat(me(access).statusCode()).isEqualTo(200);
    }

    @Test
    void missingOrInvalidRefreshDoesNotIssueAnAccess() throws Exception {
        String csrf = csrf();
        error(post(REFRESH, csrf), 401, "AUTH-008");
        login(NONE);
        cookie("RECRUIT_REFRESH").orElseThrow().setValue("malformed");
        error(post(REFRESH, csrf()), 401, "AUTH-008");
        assertThat(cookie("RECRUIT_REFRESH").isEmpty()).isTrue();
    }

    @Test
    void bearerValidationRejectsWrongPurposeExpiredAndMalformedTokens() throws Exception {
        login(NONE);
        error(me(cookie("RECRUIT_REFRESH").orElseThrow().getValue()), 401, "AUTH-007");
        error(me("malformed"), 401, "AUTH-007");
        var old = JwtTestKeys.providerAt(Instant.now().minus(Duration.ofHours(1)));
        String expired = old.issueAccessToken(1, UUID.randomUUID()).getTokenValue();
        error(me(expired), 401, "AUTH-006");
        String csrf = csrf();
        for (String path : List.of(REFRESH, LOGOUT)) {
            var request = HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + expired)
                    .header("X-CSRF-TOKEN", csrf).POST(HttpRequest.BodyPublishers.noBody()).build();
            assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(200);
        }
    }

    @Test
    void bearerUsesCurrentPermissionsAndChecksBlockedAccounts() throws Exception {
        login(NONE);
        String csrf = csrf();
        String access = exchange(csrf);
        jdbc.update("UPDATE members SET role='ADMIN', version=version+1");
        assertThat(body(me(access)).at("/data/role").asString()).isEqualTo("ADMIN");
        var refreshed = body(post(REFRESH, csrf)).path("data");
        assertThat(refreshed.at("/member/role").asString()).isEqualTo("ADMIN");
        access = refreshed.path("accessToken").asString();
        jdbc.update("UPDATE members SET role='MEMBER', version=version+1");
        assertThat(body(me(access)).at("/data/role").asString()).isEqualTo("MEMBER");
        jdbc.update("UPDATE members SET status='BLOCKED', version=version+1");
        error(me(access), 403, "AUTH-004");
        error(post(REFRESH, csrf), 403, "AUTH-004");
    }

    @Test
    void existingJdbcSecurityContextCannotReplaceABearerToken() throws Exception {
        login(NONE);
        var session = sessions.createSession();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new MemberPrincipal(members.findAll().get(0).getId()), null, List.of()));
        Session stored = session;
        stored.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        sessions.save(session);
        String id = stored.getId();
        var cookie = new HttpCookie("RECRUIT_SESSION", Base64.getEncoder()
                .encodeToString(id.getBytes(StandardCharsets.UTF_8)));
        cookie.setPath("/");
        cookie.setVersion(0);
        cookies.getCookieStore().add(uri("/"), cookie);
        assertThat(cookies.get(uri(ME), Map.of()).get("Cookie").stream()
                .anyMatch(value -> value.contains("RECRUIT_SESSION="))).isTrue();
        error(get(ME), 401, "AUTH-001");
    }

    @ParameterizedTest
    @EnumSource(value = StubGoogleProvider.Fault.class, names = "NONE", mode = EnumSource.Mode.EXCLUDE)
    void failedGoogleValidationLeavesNoServiceLogin(StubGoogleProvider.Fault fault) throws Exception {
        var callback = login(fault);
        assertThat(callback.headers().firstValue("Location").orElseThrow().endsWith("/login?authError=OAUTH-003")).isTrue();
        assertThat(cookie("RECRUIT_REFRESH").isEmpty()).isTrue();
        assertThat(members.count()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM SPRING_SESSION", Integer.class)).isZero();
    }
}
