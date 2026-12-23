package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.auth.token.TokenService;
import com.cotato.recruit.domain.member.service.GoogleProfile;
import com.cotato.recruit.domain.member.service.MasterBootstrapService;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

@Import(MasterBootstrapService.class)
class AdminMemberRoleHistoryIntegrationTest extends JwtHttpSupport {

    private static final String PATH = "/api/admin/members/role-histories";

    @Autowired MasterBootstrapService bootstrap;
    @Autowired TokenService tokens;

    @Test
    void preservesSystemRowsNullsStringIdsAndUtcWithoutProfileOrLoginData() throws Exception {
        var access = signIn();
        long master = initializeMaster();
        jdbc.update("UPDATE member_role_histories SET created_at='2026-01-02 03:04:05.123456'");
        var page = list(access, "");
        assertThat(page.propertyNames()).containsExactlyInAnyOrder("content", "page", "size", "totalElements", "totalPages");
        assertThat(page.path("page").asInt()).isZero();
        assertThat(page.path("size").asInt()).isEqualTo(20);
        assertThat(page.path("totalElements").asLong()).isOne();
        var row = page.at("/content/0");
        assertThat(row.propertyNames()).containsExactlyInAnyOrder("historyId", "targetMemberId", "targetDisplayName",
                "actorType", "actorMemberId", "actorDisplayName", "previousRole", "newRole", "changeType",
                "roleVersion", "createdAt");
        assertThat(row.path("historyId").isString()).isTrue();
        assertThat(row.path("targetMemberId").asString()).isEqualTo(Long.toString(master));
        assertThat(row.path("actorType").asString()).isEqualTo("SYSTEM");
        assertThat(row.path("actorMemberId").isNull()).isTrue();
        assertThat(row.path("actorDisplayName").isNull()).isTrue();
        assertThat(row.path("changeType").asString()).isEqualTo("INITIAL_MASTER");
        assertThat(row.path("previousRole").asString()).isEqualTo("MEMBER");
        assertThat(row.path("newRole").asString()).isEqualTo("MASTER");
        assertThat(row.path("roleVersion").asLong()).isOne();
        assertThat(row.path("createdAt").asString()).isEqualTo("2026-01-02T03:04:05.123456Z");
    }

    @Test
    void readsRealPatchHistoryAndRejectsTheDemotedViewersExistingBearer() throws Exception {
        var access = signIn();
        long master = initializeMaster();
        String csrf = csrf();
        long target = logins.login(new GoogleProfile("candidate", "candidate@example.test", "지원자")).getId();
        var other = tokens.refresh(tokens.startLogin(target).getTokenValue()).accessToken().getTokenValue();
        String query = "?targetMemberId=" + target + "&actorMemberId=" + master;
        error(request(other, query), 403, "AUTH-002");

        var grant = patchRole(target, "{\"role\":\"ADMIN\",\"expectedRoleVersion\":0}", csrf, access);
        assertThat(grant.statusCode()).isEqualTo(200);
        var event = list(other, query + "&changeType=GRANT_ADMIN").at("/content/0");
        assertThat(event.path("actorType").asString()).isEqualTo("MEMBER");
        assertThat(event.path("actorMemberId").asString()).isEqualTo(Long.toString(master));
        assertThat(event.path("targetMemberId").asString()).isEqualTo(Long.toString(target));
        assertThat(event.path("targetDisplayName").asString()).isEqualTo("지원자");
        assertThat(event.path("newRole").asString()).isEqualTo("ADMIN");

        var revoke = patchRole(target, "{\"role\":\"MEMBER\",\"expectedRoleVersion\":1}", csrf, access);
        assertThat(revoke.statusCode()).isEqualTo(200);
        error(request(other, query), 403, "AUTH-002");
        var first = list(access, query + "&size=1");
        assertThat(first.path("totalElements").asLong()).isEqualTo(2);
        assertThat(first.path("totalPages").asInt()).isEqualTo(2);
        assertThat(first.at("/content/0/changeType").asString()).isEqualTo("REVOKE_ADMIN");
        assertThat(first.at("/content/0/roleVersion").asLong()).isEqualTo(2);
        assertThat(list(access, query + "&size=1&page=1").at("/content/0")).isEqualTo(event);
        assertThat(list(access, query + "&changeType=INITIAL_MASTER").path("content").isEmpty()).isTrue();
        assertThat(list(access, "?targetMemberId=" + Long.MAX_VALUE).path("totalElements").asLong()).isZero();
    }

    @Test
    void rejectsUnauthenticatedBlockedAndOutOfScopeRequests() throws Exception {
        error(get(PATH), 401, "AUTH-001");
        error(request("invalid", ""), 401, "AUTH-007");
        String access = signIn();
        error(request(access, ""), 403, "AUTH-002");
        initializeMaster();
        error(request(access, "/1"), 403, "AUTH-002");
        jdbc.update("UPDATE members SET status='BLOCKED'");
        error(request(access, ""), 403, "AUTH-004");
    }

    @Test
    void rejectsInvalidIdsChangeTypesAndPagination() throws Exception {
        var access = signIn();
        initializeMaster();
        for (String filter : List.of("targetMemberId=0", "targetMemberId=abc", "actorMemberId=-1",
                "actorMemberId=9223372036854775808", "changeType=ADMIN", "page=-1", "page=abc",
                "size=0", "size=101", "page=2147483647&size=100")) {
            var response = request(access, "?" + filter);
            error(response, 400, "COMMON-001");
            assertThat(body(response).has("data")).isFalse();
        }
        assertThat(list(access, "?size=100").path("size").asInt()).isEqualTo(100);
    }

    private String signIn() throws Exception {
        assertThat(login(NONE).statusCode()).isEqualTo(302);
        return exchange(csrf());
    }

    private long initializeMaster() {
        var member = members.findAll().get(0);
        bootstrap.initialize(member.getId(), member.getGoogleSub());
        return member.getId();
    }

    private HttpResponse<String> request(String access, String suffix) throws Exception {
        var request = HttpRequest.newBuilder(uri(PATH + suffix)).header("Authorization", "Bearer " + access).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode list(String access, String query) throws Exception {
        var response = request(access, query);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        return body(response).path("data");
    }
}
