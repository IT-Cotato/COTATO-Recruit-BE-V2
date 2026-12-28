package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class FaqSessionIntegrationTest extends GoogleHttpSupport {

    private static final String ADMIN = "/api/admin/faq-categories";

    @BeforeEach
    void clearFaqs() {
        jdbc.update("DELETE FROM faq_categories");
    }

    @Test
    void anonymousPublicReadIsAllowedButAdminPathsAndUnsupportedMethodsStayClosed() throws Exception {
        var empty = get("/api/faqs");
        assertThat(empty.statusCode()).isEqualTo(200);
        assertThat(body(empty).path("data").isEmpty()).isTrue();
        error(get(ADMIN), 401, "AUTH-001");
        error(get(ADMIN + "/1/faqs"), 401, "AUTH-001");
        error(put(ADMIN, "{\"categories\":[]}", csrf()), 401, "AUTH-001");
        operator("ADMIN");
        error(get(ADMIN + "/1"), 403, "AUTH-002");
        error(put("/api/faqs", "{}", csrf()), 403, "AUTH-002");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "MASTER"})
    void operatorsSaveAndReadPublicContentWithStableIdsAndOrdering(String role) throws Exception {
        operator(role);
        var categories = data(put(ADMIN, """
                {"categories":[{"name":"빈 구분"},{"name":"공통"},{"name":"Design"}]}
                """, csrf()));
        long common = categories.get(1).path("id").asLong();
        long design = categories.get(2).path("id").asLong();
        String path = ADMIN + "/" + common + "/faqs";
        var saved = data(put(path, """
                {"faqs":[{"question":"질문1","answer":"첫 줄\\n둘째 줄"},
                         {"question":"질문2","answer":"답변2"}]}
                """, csrf()));
        long firstId = saved.get(0).path("id").asLong();
        long secondId = saved.get(1).path("id").asLong();
        data(put(path, """
                {"faqs":[{"id":%d,"question":"질문2 수정","answer":"수정 답변"},
                         {"id":%d,"question":"질문1","answer":"첫 줄\\n둘째 줄"}]}
                """.formatted(secondId, firstId), csrf()));
        data(put(ADMIN + "/" + design + "/faqs",
                "{\"faqs\":[{\"question\":\"디자인\",\"answer\":\"답변\"}]}", csrf()));
        data(put(ADMIN, """
                {"categories":[{"id":%d,"name":"Design"},{"id":%d,"name":"공통 질문"}]}
                """.formatted(design, common), csrf()));

        var publicRows = data(get("/api/faqs"));
        assertThat(publicRows.size()).isEqualTo(2);
        assertThat(publicRows.get(0).path("name").asString()).isEqualTo("Design");
        assertThat(publicRows.at("/1/faqs/0/id").asLong()).isEqualTo(secondId);
        assertThat(publicRows.at("/1/faqs/1/answer").asString()).isEqualTo("첫 줄\n둘째 줄");
        assertThat(data(get(path)).get(0).path("id").asLong()).isEqualTo(secondId);
        assertThat(data(get(ADMIN)).get(1).path("faqCount").asLong()).isEqualTo(2);
        data(put(ADMIN, "{\"categories\":[]}", csrf()));
        assertThat(data(get("/api/faqs")).isEmpty()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM faqs", Long.class)).isZero();
    }

    @Test
    void requiresCsrfAndCurrentOperatorRoleForBothSaveEndpoints() throws Exception {
        operator("ADMIN");
        long id = data(put(ADMIN, "{\"categories\":[{\"name\":\"공통\"}]}", csrf())).get(0).path("id").asLong();
        String path = ADMIN + "/" + id + "/faqs";
        error(put(ADMIN, "{\"categories\":[]}", null), 403, "AUTH-005");
        error(put(path, "{\"faqs\":[]}", "invalid"), 403, "AUTH-005");
        jdbc.update("UPDATE members SET role='MEMBER'");
        error(get(ADMIN), 403, "AUTH-002");
        error(get(path), 403, "AUTH-002");
        error(put(ADMIN, "{\"categories\":[]}", csrf()), 403, "AUTH-002");
        error(put(path, "{\"faqs\":[]}", csrf()), 403, "AUTH-002");
        jdbc.update("UPDATE members SET role='ADMIN', status='BLOCKED'");
        error(get(ADMIN), 403, "AUTH-004");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM faq_categories", Long.class)).isOne();
    }

    @Test
    void malformedPayloadsAndInvalidIdsDoNotChangeSavedContent() throws Exception {
        operator("ADMIN");
        long category = data(put(ADMIN, "{\"categories\":[{\"name\":\"공통\"}]}", csrf()))
                .get(0).path("id").asLong();
        String path = ADMIN + "/" + category + "/faqs";
        long faq = data(put(path, "{\"faqs\":[{\"question\":\"원본\",\"answer\":\"답변\"}]}", csrf()))
                .get(0).path("id").asLong();
        var before = data(get("/api/faqs"));
        for (String payload : List.of("{}", "{\"faqs\":null}", "{\"faqs\":[null]}",
                "{\"faqs\":[{\"question\":\" \",\"answer\":\"답변\"}]}",
                "{\"faqs\":[{\"question\":\"" + "질".repeat(81) + "\",\"answer\":\"답변\"}]}",
                "{\"faqs\":[{\"question\":\"질문\",\"answer\":\"" + "답".repeat(1001) + "\"}]}")) {
            error(put(path, payload, csrf()), 400, "COMMON-001");
        }
        error(put(path, """
                {"faqs":[{"id":%d,"question":"수정1","answer":"답변"},
                         {"id":%d,"question":"수정2","answer":"답변"}]}
                """.formatted(faq, faq), csrf()), 400, "FAQ-002");
        error(put(ADMIN, "{\"categories\":[{\"name\":\"Design\"},{\"name\":\"design\"}]}", csrf()),
                409, "FAQ-003");
        error(get(ADMIN + "/0/faqs"), 400, "COMMON-001");
        error(get(ADMIN + "/9223372036854775807/faqs"), 404, "FAQ-001");
        error(put(ADMIN + "/9223372036854775807/faqs", "{\"faqs\":[]}", csrf()), 404, "FAQ-001");
        assertThat(data(get("/api/faqs"))).isEqualTo(before);
    }

    @Test
    void swaggerDescribesPublicReadAndSessionAdminSave() throws Exception {
        var publicSpec = body(get("/v3/api-docs/faqs"));
        assertThat(publicSpec.at("/paths/~1api~1faqs/get/security").isMissingNode()).isTrue();
        var admin = body(get("/v3/api-docs/admin-faqs"));
        assertThat(admin.at("/paths/~1api~1admin~1faq-categories/put/security/0").has("sessionCookie")).isTrue();
        boolean csrfDocumented = false;
        for (var parameter : admin.at("/paths/~1api~1admin~1faq-categories/put/parameters")) {
            if (parameter.path("name").asString().equals("X-CSRF-TOKEN")) csrfDocumented = true;
        }
        assertThat(csrfDocumented).isTrue();
    }

    private void operator(String role) throws Exception {
        assertThat(login(NONE).statusCode()).isEqualTo(302);
        jdbc.update("UPDATE members SET role=?", role);
    }

    private String csrf() throws Exception {
        return body(get("/api/auth/csrf")).at("/data/token").asString();
    }

    private HttpResponse<String> put(String path, String payload, String csrf) throws Exception {
        var request = HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(payload));
        if (csrf != null) request.header("X-CSRF-TOKEN", csrf);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode data(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(body(response).path("success").asBoolean()).isTrue();
        return body(response).path("data");
    }

    private void error(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(body(response).path("code").asString()).isEqualTo(code);
    }
}
