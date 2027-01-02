package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;

class AdminMailSessionIntegrationTest extends GoogleHttpSupport {

    @Test
    void resolvesCurrentOperatorRoleAndDocumentsTheSessionMode() throws Exception {
        String path = "/api/admin/mail-templates";
        assertThat(login(NONE).statusCode()).isEqualTo(302);
        assertThat(get(path).statusCode()).isEqualTo(403);
        long memberId = members.findAll().get(0).getId();
        jdbc.update("UPDATE members SET role = 'ADMIN' WHERE id = ?", memberId);
        assertThat(get(path).statusCode()).isEqualTo(200);

        var csrf = body(get("/api/auth/csrf")).path("data");
        var request = HttpRequest.newBuilder(uri("/api/admin/mails/recipients/preview"))
                .header("Content-Type", "application/json")
                .header(csrf.path("headerName").asString(), csrf.path("token").asString())
                .POST(HttpRequest.BodyPublishers.ofString("{\"directEmails\":[\"recipient@example.test\"]}"))
                .build();
        assertThat(body(client.send(request, HttpResponse.BodyHandlers.ofString())).at("/data/totalCount").asInt())
                .isOne();
        var docs = get("/v3/api-docs/admin-mails");
        assertThat(docs.statusCode()).isEqualTo(200);
        assertThat(body(docs).path("paths").path(path).at("/get/security/0").has("sessionCookie")).isTrue();
    }
}
