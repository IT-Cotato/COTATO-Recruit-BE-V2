package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FaqJwtIntegrationTest extends JwtHttpSupport {

    private static final String ADMIN = "/api/admin/faq-categories";

    @BeforeEach
    void clearFaqs() {
        jdbc.update("DELETE FROM faq_categories");
    }

    @Test
    void anonymousPublicReadAndBearerAdminSaveUseDifferentAccessRules() throws Exception {
        assertThat(get("/api/faqs").statusCode()).isEqualTo(200);
        error(get(ADMIN), 401, "AUTH-001");
        assertThat(login(NONE).statusCode()).isEqualTo(302);
        String access = exchange(csrf());
        error(request(ADMIN, access, null, null), 403, "AUTH-002");
        jdbc.update("UPDATE members SET role='ADMIN'");
        error(get(ADMIN), 401, "AUTH-001");
        String payload = "{\"categories\":[{\"name\":\"공통\"}]}";
        error(request(ADMIN, access, payload, null), 403, "AUTH-005");
        error(request(ADMIN, access, payload, "invalid"), 403, "AUTH-005");
        var saved = request(ADMIN, access, payload, csrf());
        assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
        long category = body(saved).at("/data/0/id").asLong();
        String path = ADMIN + "/" + category + "/faqs";
        error(request(path, access, "{\"faqs\":[]}", null), 403, "AUTH-005");
        assertThat(request(path, access,
                "{\"faqs\":[{\"question\":\"질문\",\"answer\":\"답변\"}]}", csrf()).statusCode()).isEqualTo(200);
        assertThat(request(path, access, null, null).statusCode()).isEqualTo(200);
        assertThat(body(get("/api/faqs")).at("/data/0/faqs/0/answer").asString()).isEqualTo("답변");

        jdbc.update("UPDATE members SET role='MEMBER'");
        error(request(ADMIN, access, null, null), 403, "AUTH-002");
        error(request(path, access, "{\"faqs\":[]}", csrf()), 403, "AUTH-002");
        jdbc.update("UPDATE members SET role='ADMIN', status='BLOCKED'");
        error(request(ADMIN, access, null, null), 403, "AUTH-004");
    }

    @Test
    void invalidBearerAndUnauthenticatedSaveDoNotReachContentService() throws Exception {
        error(request(ADMIN, "invalid", null, null), 401, "AUTH-007");
        error(request(ADMIN, null, "{\"categories\":[]}", csrf()), 401, "AUTH-001");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM faq_categories", Long.class)).isZero();
    }

    @Test
    void swaggerUsesBearerForAdminAndNoAuthenticationForPublicFaqs() throws Exception {
        var admin = body(get("/v3/api-docs/admin-faqs"));
        assertThat(admin.at("/paths/~1api~1admin~1faq-categories/get/security/0").has("bearerAuth")).isTrue();
        assertThat(admin.at("/paths/~1api~1admin~1faq-categories/put/security/0").has("bearerAuth")).isTrue();
        var publicSpec = body(get("/v3/api-docs/faqs"));
        assertThat(publicSpec.at("/paths/~1api~1faqs/get/security").isMissingNode()).isTrue();
    }

    private HttpResponse<String> request(String path, String access, String payload, String csrf) throws Exception {
        var request = HttpRequest.newBuilder(uri(path));
        if (access != null) request.header("Authorization", "Bearer " + access);
        if (csrf != null) request.header("X-CSRF-TOKEN", csrf);
        if (payload == null) request.GET();
        else request.header("Content-Type", "application/json").PUT(HttpRequest.BodyPublishers.ofString(payload));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
