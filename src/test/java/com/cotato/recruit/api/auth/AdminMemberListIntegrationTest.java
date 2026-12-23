package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class AdminMemberListIntegrationTest extends JwtHttpSupport {

    private static final String PATH = "/api/admin/members";

    @Test
    void checksCurrentRoleAndStatusOnEveryRequestWithTheSameBearer() throws Exception {
        error(get(PATH), 401, "AUTH-001");
        error(request("invalid", ""), 401, "AUTH-007");
        var access = signIn();
        error(request(access, ""), 403, "AUTH-002");

        jdbc.update("UPDATE members SET role='ADMIN'");
        var first = list(access, "");
        assertSummary(first, 1, 1, 0);
        assertThat(first.path("page").asInt()).isZero();
        assertThat(first.path("size").asInt()).isEqualTo(20);
        jdbc.update("UPDATE members SET role='MASTER'");
        assertThat(list(access, "").at("/content/0/role").asString()).isEqualTo("MASTER");
        jdbc.update("UPDATE members SET role='MEMBER'");
        error(request(access, ""), 403, "AUTH-002");
        jdbc.update("UPDATE members SET role='ADMIN', status='BLOCKED'");
        error(request(access, ""), 403, "AUTH-004");
    }

    @Test
    void summaryIncludesAllRegistrationsWhileSearchAndPaginationOnlyAffectMatchingRows() throws Exception {
        String access = admin();
        add("master", "운영 책임자", "MASTER");
        add("first", "운영 지원자", "MEMBER");
        add("second", "운영 지원자", "MEMBER");
        jdbc.update("UPDATE members SET status='BLOCKED' WHERE google_sub='first'");

        var data = list(access, "?role=MEMBER&keyword=" + encode("  운영  ") + "&size=1");
        assertSummary(data, 4, 2, 2);
        assertThat(data.path("totalElements").asLong()).isEqualTo(2);
        assertThat(data.path("totalPages").asInt()).isEqualTo(2);
        assertThat(data.path("content").size()).isOne();
        var row = data.at("/content/0");
        assertThat(row.propertyNames()).containsExactlyInAnyOrder(
                "memberId", "displayName", "email", "createdAt", "role", "roleVersion");
        assertThat(row.path("roleVersion").asLong()).isZero();
        assertThat(row.path("memberId").isString()).isTrue();
        assertThat(row.path("email").asString()).isEqualTo("second@example.test");
        assertThat(row.path("createdAt").asString()).isEqualTo("2026-01-02T03:04:05.123456Z");

        var next = list(access, "?role=MEMBER&page=1&size=1");
        assertThat(next.at("/content/0/email").asString()).isEqualTo("first@example.test");
        assertThat(next.path("page").asInt()).isOne();
        var staff = list(access, "?role=ADMIN");
        assertThat(staff.path("totalElements").asLong()).isEqualTo(2);
        assertThat(staff.at("/content/0/role").asString()).isEqualTo("MASTER");
        assertThat(staff.at("/content/1/role").asString()).isEqualTo("ADMIN");

        var empty = list(access, "?role=MEMBER&keyword=master");
        assertThat(empty.path("content").isEmpty()).isTrue();
        assertThat(empty.path("totalElements").asLong()).isZero();
        assertThat(empty.path("totalPages").asInt()).isZero();
        assertSummary(empty, 4, 2, 2);
        var pastEnd = list(access, "?role=ALL&keyword=%20%20&page=2&size=3");
        assertThat(pastEnd.path("content").isEmpty()).isTrue();
        assertThat(pastEnd.path("totalElements").asLong()).isEqualTo(4);
    }

    @Test
    void treatsSqlWildcardsAsTextAndMatchesEmailEvenWhenNameIsNull() throws Exception {
        String access = admin();
        add("no-name", null, "MEMBER");
        add("symbols", "100%_! 합격", "MEMBER");
        add("plain", "100점 합격", "MEMBER");
        for (String term : List.of("%", "_", "!", "%_!", "100%", "SYMBOLS@EXAMPLE")) {
            var result = list(access, "?keyword=" + encode(term));
            assertThat(result.path("totalElements").asLong()).as(term).isOne();
            assertThat(result.at("/content/0/email").asString()).isEqualTo("symbols@example.test");
        }
        var byEmail = list(access, "?keyword=NO-NAME");
        assertThat(byEmail.path("totalElements").asLong()).isOne();
        assertThat(byEmail.at("/content/0/displayName").isNull()).isTrue();
        assertThat(list(access, "?keyword=" + encode("' OR 1=1 --")).path("totalElements").asLong()).isZero();
    }

    @Test
    void rejectsInvalidFiltersAndOutOfRangePaginationWithoutLeakingSearchText() throws Exception {
        String access = admin();
        for (String invalid : List.of("role=MASTER", "role=other", "page=-1", "page=abc", "size=0",
                "size=101", "page=2147483647&size=100", "keyword=" + "x".repeat(321))) {
            var response = request(access, "?" + invalid);
            error(response, 400, "COMMON-001");
            assertThat(body(response).has("data")).isFalse();
            assertThat(response.body()).doesNotContain("x".repeat(321));
        }
        assertThat(list(access, "?size=100&keyword=" + "x".repeat(320)).path("size").asInt()).isEqualTo(100);
    }

    private String signIn() throws Exception {
        assertThat(login(NONE).statusCode()).isEqualTo(302);
        return exchange(csrf());
    }

    private String admin() throws Exception {
        String access = signIn();
        jdbc.update("UPDATE members SET role='ADMIN', display_name='관리자', email='admin@example.test', "
                + "created_at='2026-01-01 00:00:00'");
        return access;
    }

    private void add(String subject, String name, String role) {
        jdbc.update("""
                INSERT INTO members (google_sub, email, display_name, role, created_at)
                VALUES (?, ?, ?, ?, '2026-01-02 03:04:05.123456')
                """, subject, subject + "@example.test", name, role);
    }

    private HttpResponse<String> request(String access, String query) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(PATH + query)).header("Authorization", "Bearer " + access)
                .GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode list(String access, String query) throws Exception {
        var response = request(access, query);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        return body(response).path("data");
    }

    private void assertSummary(JsonNode data, int total, int admins, int ordinary) {
        assertThat(data.at("/summary/totalCount").asInt()).isEqualTo(total);
        assertThat(data.at("/summary/adminCount").asInt()).isEqualTo(admins);
        assertThat(data.at("/summary/memberCount").asInt()).isEqualTo(ordinary);
    }
}
