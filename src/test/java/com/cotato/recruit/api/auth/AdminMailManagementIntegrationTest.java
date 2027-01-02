package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

@TestPropertySource(properties = {
        "FRONTEND_BASE_URL=https://recruit.cotato.kr",
        "LOCAL_FRONTEND_BASE_URL=https://local-recruit.cotato.kr:3000"
})
class AdminMailManagementIntegrationTest extends JwtHttpSupport {

    private static final String TEMPLATES = "/api/admin/mail-templates";
    private static final String MAILS = "/api/admin/mails";
    private static final String PREVIEW = MAILS + "/recipients/preview";
    private static final String LOCAL = "https://local-recruit.cotato.kr:3000";
    private static final String EMPTY_PREVIEW = """
            {"directEmails":[]}
            """;

    private String access;
    private String csrf;

    @AfterEach
    void removeTestMailData() {
        jdbc.update("DELETE FROM mails");
        jdbc.update("DELETE FROM mail_templates WHERE updated_by IS NOT NULL");
    }

    @Test
    void listsThreeDefaultTemplatesAndReturnsBodyOnDetail() throws Exception {
        signInAs("MASTER");

        var page = data(send("GET", TEMPLATES + "?page=0&size=2", null), 200);
        assertThat(page.path("totalElements").asInt()).isEqualTo(3);
        assertThat(page.path("totalPages").asInt()).isEqualTo(2);
        assertThat(page.path("content").size()).isEqualTo(2);
        assertThat(page.at("/content/0").has("body")).isFalse();
        String id = page.at("/content/0/templateId").asString();
        var detail = data(send("GET", TEMPLATES + "/" + id, null), 200);
        assertThat(detail.path("templateId").isString()).isTrue();
        assertThat(detail.path("body").asString()).contains("https://recruit.cotato.kr");
        assertThat(detail.path("updatedBy").isNull()).isTrue();
        assertThat(data(send("GET", TEMPLATES + "?page=2&size=2", null), 200).path("content").isEmpty()).isTrue();
    }

    @Test
    void createsUpdatesDuplicatesAndDeletesATemplate() throws Exception {
        long operator = signInAs("ADMIN");

        var created = data(send("POST", TEMPLATES, template("원본", "초기 제목", null)), 201);
        String id = created.path("templateId").asString();
        String path = TEMPLATES + "/" + id;
        assertThat(created.path("version").asLong()).isZero();
        assertThat(created.path("updatedBy").asString()).isEqualTo(Long.toString(operator));
        assertThat(created.path("body").asString()).doesNotContain("style=");

        var updated = data(send("PUT", path, template("변경", "수정 제목", 0L)), 200);
        assertThat(updated.path("version").asLong()).isOne();
        error(send("PUT", path, template("오래된 값", "저장하지 않음", 0L)), 409, "MAIL-002");

        var duplicate = data(send("POST", path + "/duplicate", null), 201);
        String duplicateId = duplicate.path("templateId").asString();
        assertThat(duplicateId).isNotEqualTo(id);
        assertThat(duplicate.path("name").asString()).isEqualTo("변경 사본");
        assertThat(duplicate.path("subject").asString()).isEqualTo("수정 제목");
        assertThat(duplicate.path("version").asLong()).isZero();
        data(send("DELETE", path, null), 200);
        error(send("GET", path, null), 404, "MAIL-001");
        assertThat(data(send("GET", TEMPLATES + "/" + duplicateId, null), 200).path("name").asString())
                .isEqualTo("변경 사본");
    }

    @Test
    void templateEditsAndDeletionPreserveScheduledAndSentSnapshots() throws Exception {
        long operator = signInAs("ADMIN");
        var template = data(send("POST", TEMPLATES, template("예약 당시 이름", "템플릿 제목", null)), 201);
        long id = template.path("templateId").asLong();
        for (String status : List.of("SCHEDULED", "SENT")) {
            jdbc.update("""
                    INSERT INTO mails (template_id, template_name, sender_name, subject, body,
                                       status, sender_id, generation)
                    VALUES (?, '예약 당시 이름', '코테이토', '보관 제목', '<p>보관 본문</p>', ?, ?, 16)
                    """, id, status, operator);
        }
        var path = TEMPLATES + "/" + id;

        data(send("PUT", path, template("새 이름", "새 제목", 0L)), 200);
        data(send("DELETE", path, null), 200);

        var rows = jdbc.queryForList("SELECT template_id, template_name, subject, body, generation, status FROM mails");
        assertThat(rows).hasSize(2).allSatisfy(row -> assertThat(row)
                .containsEntry("template_id", null).containsEntry("template_name", "예약 당시 이름")
                .containsEntry("subject", "보관 제목").containsEntry("body", "<p>보관 본문</p>")
                .containsEntry("generation", 16));
        assertThat(rows).extracting(row -> row.get("status")).containsExactlyInAnyOrder("SCHEDULED", "SENT");
    }

    @Test
    void rejectsInvalidTemplateAndPaginationInputs() throws Exception {
        signInAs("ADMIN");

        error(send("POST", TEMPLATES, template("제목 제한", "가".repeat(81), null)), 400, "COMMON-001");
        error(send("POST", TEMPLATES, template("제목 제한", "앞 줄\n뒤 줄", null)), 400, "COMMON-001");
        error(send("GET", TEMPLATES + "?page=-1", null), 400, "COMMON-001");
        error(send("GET", TEMPLATES + "?size=101", null), 400, "COMMON-001");
        error(send("GET", TEMPLATES + "/0", null), 400, "COMMON-001");
        error(send("PUT", TEMPLATES + "/1", template("이름", "제목", null)), 400, "COMMON-001");
    }

    @Test
    void previewsDirectAddressesInOrderWithDuplicateExclusionAndInvalidCounts() throws Exception {
        signInAs("ADMIN");
        var input = """
                {"directEmails":[" A@example.test ","a@EXAMPLE.test","invalid","b@example.test",
                                 "B@example.test","x+tag@example.test"," ",null],
                 "excludedEmails":[" b@EXAMPLE.test ","missing@example.test"]}
                """;

        var data = data(send("POST", PREVIEW, input), 200);

        assertThat(data.path("recipients")).isEqualTo(json.readTree("[\"A@example.test\",\"x+tag@example.test\"]"));
        assertThat(data.path("totalCount").asInt()).isEqualTo(2);
        assertThat(data.path("duplicateCount").asInt()).isEqualTo(2);
        assertThat(data.path("excludedCount").asInt()).isOne();
        assertThat(data.path("invalidCount").asInt()).isEqualTo(3);
        assertThat(data.path("invalidIndices")).isEqualTo(json.readTree("[2,6,7]"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mails", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mail_recipients", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mail_delivery_attempts", Long.class)).isZero();
    }

    @Test
    void previewsA150AddressWorkloadAndChecksRequestBounds() throws Exception {
        signInAs("MASTER");
        var emails = new ArrayList<>(IntStream.range(0, 150).mapToObj(i -> "recipient" + i + "@example.test").toList());
        emails.add(" RECIPIENT0@example.test ");
        emails.add("invalid");
        String input = json.writeValueAsString(Map.of("directEmails", emails, "excludedEmails", List.of(
                "recipient1@example.test", "recipient2@example.test")));

        var result = data(send("POST", PREVIEW, input), 200);
        assertThat(result.path("totalCount").asInt()).isEqualTo(148);
        assertThat(result.path("duplicateCount").asInt()).isOne();
        assertThat(result.path("excludedCount").asInt()).isEqualTo(2);
        assertThat(result.path("invalidIndices")).isEqualTo(json.readTree("[151]"));
        assertThat(data(send("POST", PREVIEW, EMPTY_PREVIEW), 200).path("totalCount").asInt()).isZero();
        error(send("POST", PREVIEW, "{}"), 400, "COMMON-001");
        error(send("POST", PREVIEW, "{\"directEmails\":[],\"excludedEmails\":[\"bad\"]}"), 400, "COMMON-001");
        var oversized = json.writeValueAsString(Map.of("directEmails",
                Collections.nCopies(1001, "recipient@example.test")));
        error(send("POST", PREVIEW, oversized), 400, "COMMON-001");
    }

    @Test
    void appliesLoginRoleAndCsrfChecks() throws Exception {
        error(send("GET", TEMPLATES, null), 401, "AUTH-001");
        csrf = csrf();
        error(send("POST", PREVIEW, EMPTY_PREVIEW), 401, "AUTH-001");

        long id = signInAs("MEMBER");
        error(send("GET", TEMPLATES, null), 403, "AUTH-002");
        error(send("POST", PREVIEW, EMPTY_PREVIEW), 403, "AUTH-002");
        error(send("POST", TEMPLATES, template("템플릿", "제목", null)), 403, "AUTH-002");

        jdbc.update("UPDATE members SET role = 'ADMIN' WHERE id = ?", id);
        data(send("GET", TEMPLATES, null), 200);
        String validCsrf = csrf;
        csrf = null;
        error(send("POST", PREVIEW, EMPTY_PREVIEW), 403, "AUTH-005");
        error(send("DELETE", TEMPLATES + "/1", null), 403, "AUTH-005");

        csrf = validCsrf;
        jdbc.update("UPDATE members SET role = 'MEMBER' WHERE id = ?", id);
        error(send("GET", TEMPLATES, null), 403, "AUTH-002");
        error(send("POST", PREVIEW, EMPTY_PREVIEW), 403, "AUTH-002");
        jdbc.update("UPDATE members SET status = 'BLOCKED' WHERE id = ?", id);
        error(send("GET", TEMPLATES, null), 403, "AUTH-004");
    }

    @Test
    void documentsBearerAndCsrfAndAllowsTheConfiguredLocalOrigin() throws Exception {
        var docs = get("/v3/api-docs/admin-mails");
        assertThat(docs.statusCode()).isEqualTo(200);
        var paths = body(docs).path("paths");
        assertThat(paths.propertyNames()).containsExactlyInAnyOrder(TEMPLATES, TEMPLATES + "/{templateId}",
                TEMPLATES + "/{templateId}/duplicate", PREVIEW);
        assertThat(paths.path(TEMPLATES).at("/get/security/0").has("bearerAuth")).isTrue();
        assertThat(paths.path(TEMPLATES).at("/get/responses/503").isObject()).isTrue();
        var specs = List.of(
                Map.entry(TEMPLATES, "post"),
                Map.entry(TEMPLATES + "/{templateId}", "put"),
                Map.entry(TEMPLATES + "/{templateId}", "delete"),
                Map.entry(TEMPLATES + "/{templateId}/duplicate", "post"),
                Map.entry(PREVIEW, "post"));
        for (var spec : specs) {
            var route = paths.path(spec.getKey()).path(spec.getValue());
            assertThat(route.at("/security/0").has("bearerAuth")).isTrue();
            assertThat(route.path("parameters").toString()).contains("X-CSRF-TOKEN");
            assertThat(route.at("/responses/401").isObject()).isTrue();
            var preflight = preflight(LOCAL, spec.getKey().replace("{templateId}", "1"),
                    spec.getValue().toUpperCase(Locale.ROOT), "Authorization,Content-Type,X-CSRF-TOKEN");
            assertThat(preflight.statusCode()).isEqualTo(200);
            assertThat(preflight.headers().firstValue("Access-Control-Allow-Origin")).contains(LOCAL);
        }
        assertThat(preflight(LOCAL, MAILS, "POST", "Authorization,Content-Type,X-CSRF-TOKEN").statusCode())
                .isEqualTo(403);
    }

    private long signInAs(String role) throws Exception {
        assertThat(login(NONE).statusCode()).isEqualTo(302);
        long memberId = members.findAll().get(0).getId();
        jdbc.update("UPDATE members SET role = ? WHERE id = ?", role, memberId);
        csrf = csrf();
        access = exchange(csrf);
        return memberId;
    }

    private String template(String name, String subject, Long version) {
        var input = new LinkedHashMap<String, Object>();
        input.put("name", name);
        input.put("senderName", "코테이토");
        input.put("subject", subject);
        input.put("body", "<p style=\"color:red\"><strong>안내</strong></p>");
        input.put("version", version);
        return json.writeValueAsString(input);
    }

    private HttpResponse<String> send(String method, String path, String payload) throws Exception {
        var request = HttpRequest.newBuilder(uri(path));
        if (access != null) {
            request.header("Authorization", "Bearer " + access);
        }
        if (csrf != null) {
            request.header("X-CSRF-TOKEN", csrf);
        }
        if (payload != null) {
            request.header("Content-Type", "application/json");
        }
        return client.send(request.method(method, payload == null
                ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(payload)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode data(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).isEqualTo(status);
        return body(response).path("data");
    }
}
