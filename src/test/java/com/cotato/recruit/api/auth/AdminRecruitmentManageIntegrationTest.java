package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** 공고 수정·삭제·조기 마감·다시 모집 API 를 HTTP 부터 DB 까지 확인한다. 세부 규칙은 단위 테스트가 맡는다. */
@Tag("integration")
class AdminRecruitmentManageIntegrationTest extends JwtHttpSupport {

    private static final String PATH = "/api/admin/recruitments";

    // 접수 마감이 현재 이후여야 하므로 먼 미래를 쓴다. 지난 일정은 SQL 로 직접 넣는다.
    private static final String BODY = """
            {"version":%d,"publishStatus":"%s","generation":15,"part":"%s","title":"%s",
             "regularSession":"매주 금요일","activityPeriod":"6개월","content":"<p>본문</p>",
             "applicationStartAt":"%s","applicationEndAt":"%s","documentResultAt":"2099-02-10T00:00:00Z",
             "interviewStartDate":"2099-03-01","interviewEndDate":"2099-03-02","finalResultAt":"%s"}
            """;

    private String csrf;
    private String access;

    // 다음 테스트의 회원 삭제가 외래 키에 막히지 않게 지운다.
    @AfterEach
    void removeData() {
        jdbc.update("DELETE FROM applications");
        jdbc.update("DELETE FROM application_forms");
        jdbc.update("DELETE FROM recruitments");
    }

    @Test
    @DisplayName("수정하면 값과 최종 수정자를 저장하고 늘어난 version 을 돌려준다")
    void updateSavesValuesAndReturnsNewVersion() throws Exception {
        // Given
        operator();
        long id = insert("PUBLISHED", "2099-01-01", "2099-02-01");
        long actor = members.findAll().get(0).getId();

        // When
        var response = put(id, body(0, "PUBLISHED", "BACKEND", "새 제목"));

        // Then
        var data = data(response);
        assertThat(data.path("title").asString()).isEqualTo("새 제목");
        assertThat(data.path("version").asLong()).isOne();
        assertThat(data(send("GET", PATH + "/" + id, null)).path("version").asLong()).isOne();
        assertThat(jdbc.queryForMap("SELECT title, updated_by FROM recruitments WHERE id=?", id))
                .containsEntry("title", "새 제목").containsEntry("updated_by", actor);
    }

    @Test
    @DisplayName("불러온 뒤 다른 변경이 있었으면 덮어쓰지 않는다")
    void staleVersionIsRejected() throws Exception {
        // Given
        operator();
        long id = insert("PUBLISHED", "2099-01-01", "2099-02-01");
        data(put(id, body(0, "PUBLISHED", "BACKEND", "먼저")));

        // When / Then
        error(put(id, body(0, "PUBLISHED", "BACKEND", "나중")), 409, "RECRUITMENT-005");
        assertThat(title(id)).isEqualTo("먼저");
    }

    @Test
    @DisplayName("같은 version 으로 동시에 수정하면 하나만 저장한다")
    void concurrentUpdatesWithTheSameVersionSaveOnlyOne() throws Exception {
        // Given
        operator();
        long id = insert("PUBLISHED", "2099-01-01", "2099-02-01");

        // When
        var first = CompletableFuture.supplyAsync(() -> putQuietly(id, body(0, "PUBLISHED", "BACKEND", "하나")));
        var second = CompletableFuture.supplyAsync(() -> putQuietly(id, body(0, "PUBLISHED", "BACKEND", "둘")));

        // Then
        assertThat(List.of(first.get().statusCode(), second.get().statusCode())).containsExactlyInAnyOrder(200, 409);
    }

    @Test
    @DisplayName("공개한 공고의 파트를 바꾸거나 비공개로 되돌리면 409 이다")
    void publishedRecruitmentRejectsFixedValueChanges() throws Exception {
        // Given
        operator();
        long id = insert("PUBLISHED", "2099-01-01", "2099-02-01");

        // When / Then
        error(put(id, body(0, "PUBLISHED", "DESIGN", "제목")), 409, "RECRUITMENT-004");
        error(put(id, body(0, "DRAFT", "BACKEND", "제목")), 409, "RECRUITMENT-004");
        assertThat(title(id)).isEqualTo("백엔드");
    }

    @Test
    @DisplayName("임시저장 공고를 이어 써서 공개할 수 있다")
    void draftIsCompletedAndPublished() throws Exception {
        // Given
        operator();
        var created = send("POST", PATH, "{\"publishStatus\":\"DRAFT\"}");
        long id = body(created).at("/data/recruitmentId").asLong();

        // When
        var data = data(put(id, body(0, "PUBLISHED", "DESIGN", "디자인 모집")));

        // Then
        assertThat(data.path("publishStatus").asString()).isEqualTo("PUBLISHED");
        assertThat(data.path("status").asString()).isEqualTo("SCHEDULED");
        assertThat(data.path("part").asString()).isEqualTo("DESIGN");
    }

    @Test
    @DisplayName("접수가 끝난 공고는 마감을 그대로 보내면 발표일을 고칠 수 있다")
    void announcementDateIsChangedAfterDeadline() throws Exception {
        // Given
        operator();
        long id = insert("PUBLISHED", "2000-01-01", "2000-02-01");

        // When
        var data = data(put(id, BODY.formatted(0, "PUBLISHED", "BACKEND", "백엔드",
                "2000-01-01T00:00:00Z", "2000-02-01T00:00:00Z", "2099-03-20T00:00:00Z")));

        // Then
        assertThat(data.path("finalResultAt").asString()).isEqualTo("2099-03-20T00:00:00Z");
        error(put(id, BODY.formatted(1, "PUBLISHED", "BACKEND", "백엔드",
                "2000-01-01T00:00:00Z", "2000-02-02T00:00:00Z", "2099-03-20T00:00:00Z")),
                400, "RECRUITMENT-002");
    }

    @Test
    @DisplayName("삭제한 공고는 조회·수정할 수 없고 제출된 지원서는 남는다")
    void deletedRecruitmentDisappearsButApplicationsRemain() throws Exception {
        // Given
        operator();
        long id = insert("PUBLISHED", "2000-01-01", "2099-02-01");
        apply(id);

        // When
        var response = send("DELETE", PATH + "/" + id, null);

        // Then
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(body(response).has("data")).isFalse();
        error(send("GET", PATH + "/" + id, null), 404, "RECRUITMENT-003");
        error(send("DELETE", PATH + "/" + id, null), 404, "RECRUITMENT-003");
        error(put(id, body(1, "PUBLISHED", "BACKEND", "제목")), 404, "RECRUITMENT-003");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recruitments WHERE deleted_at IS NOT NULL", Long.class))
                .isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM applications", Long.class)).isOne();
    }

    @Test
    @DisplayName("모집 중인 공고를 조기 마감하고 다시 모집할 수 있다")
    void openRecruitmentIsClosedAndReopened() throws Exception {
        // Given
        operator();
        long id = insert("PUBLISHED", "2000-01-01", "2099-02-01");

        // When / Then
        var closed = data(send("POST", PATH + "/" + id + "/close", null));
        assertThat(closed.path("status").asString()).isEqualTo("CLOSED");
        assertThat(closed.path("closedEarly").asBoolean()).isTrue();
        error(send("POST", PATH + "/" + id + "/close", null), 409, "RECRUITMENT-004");
        var reopened = data(send("POST", PATH + "/" + id + "/reopen", null));
        assertThat(reopened.path("status").asString()).isEqualTo("OPEN");
        assertThat(reopened.path("closedEarly").asBoolean()).isFalse();
        error(send("POST", PATH + "/" + id + "/reopen", null), 409, "RECRUITMENT-004");
    }

    @Test
    @DisplayName("접수 마감이 지난 조기 마감 공고는 다시 모집할 수 없다")
    void reopenAfterDeadlineIsRejected() throws Exception {
        // Given
        operator();
        long id = insert("PUBLISHED", "2000-01-01", "2000-02-01");
        jdbc.update("UPDATE recruitments SET closed_early_at='2000-01-10' WHERE id=?", id);

        // When
        var response = send("POST", PATH + "/" + id + "/reopen", null);

        // Then
        error(response, 409, "RECRUITMENT-004");
        assertThat(body(response).path("message").asString()).contains("마감 일시를 바꿔");
    }

    @Test
    @DisplayName("version 이 없는 수정과 없는 공고의 변경은 거절한다")
    void missingVersionAndUnknownRecruitmentAreRejected() throws Exception {
        // Given
        operator();
        long id = insert("PUBLISHED", "2099-01-01", "2099-02-01");

        // When / Then
        error(put(id, "{\"publishStatus\":\"DRAFT\"}"), 400, "COMMON-001");
        error(put(999999, body(0, "PUBLISHED", "BACKEND", "제목")), 404, "RECRUITMENT-003");
        error(send("POST", PATH + "/999999/close", null), 404, "RECRUITMENT-003");
        error(send("POST", PATH + "/999999/reopen", null), 404, "RECRUITMENT-003");
    }

    @Test
    @DisplayName("로그인, 운영진 권한, CSRF 토큰이 없으면 바꿀 수 없다")
    void onlyOperatorsWithCsrfTokenCanChange() throws Exception {
        // Given
        String anonymousCsrf = csrf();
        csrf = anonymousCsrf;
        assertAllRejected(401, "AUTH-001");
        login(NONE);
        csrf = csrf();
        access = exchange(csrf);

        // When / Then
        assertAllRejected(403, "AUTH-002");
        jdbc.update("UPDATE members SET role='ADMIN', status='BLOCKED'");
        assertAllRejected(403, "AUTH-004");
        jdbc.update("UPDATE members SET status='ACTIVE'");
        csrf = null;
        assertAllRejected(403, "AUTH-005");
    }

    @Test
    @DisplayName("문서 그룹의 변경 API 에 Bearer 인증과 CSRF 헤더가 표시된다")
    void swaggerGroupDescribesProtectedChanges() throws Exception {
        // When
        var paths = body(get("/v3/api-docs/admin-recruitments")).path("paths");
        var one = paths.path(PATH + "/{recruitmentId}");

        // Then
        for (var operation : List.of(one.path("put"), one.path("delete"),
                paths.path(PATH + "/{recruitmentId}/close").path("post"),
                paths.path(PATH + "/{recruitmentId}/reopen").path("post"))) {
            assertThat(operation.at("/security/0/bearerAuth").isArray()).isTrue();
            assertThat(operation.path("parameters").toString()).contains("X-CSRF-TOKEN");
            assertThat(operation.path("responses").propertyNames()).contains("200", "401", "403", "404", "503");
        }
    }

    private void assertAllRejected(int status, String code) throws Exception {
        error(put(1, body(0, "PUBLISHED", "BACKEND", "제목")), status, code);
        error(send("DELETE", PATH + "/1", null), status, code);
        error(send("POST", PATH + "/1/close", null), status, code);
        error(send("POST", PATH + "/1/reopen", null), status, code);
    }

    private void operator() throws Exception {
        login(NONE);
        csrf = csrf();
        access = exchange(csrf);
        jdbc.update("UPDATE members SET role='ADMIN'");
    }

    private static String body(long version, String publishStatus, String part, String title) {
        return BODY.formatted(version, publishStatus, part, title,
                "2099-01-01T00:00:00Z", "2099-02-01T00:00:00Z", "2099-03-10T00:00:00Z");
    }

    // 지난 일정과 진행 중인 일정은 등록 API 로 만들 수 없어 직접 넣는다. 날짜는 UTC 자정이다.
    private long insert(String publishStatus, String start, String end) {
        long actor = members.findAll().get(0).getId();
        jdbc.update("""
                INSERT INTO recruitments (generation, part, recruitment_type, title, regular_session, activity_period,
                    content, application_start_at, application_end_at, document_result_at, interview_start_date,
                    interview_end_date, final_result_at, publish_status, created_by, updated_by)
                VALUES (15, 'BACKEND', 'REGULAR', '백엔드', '매주 금요일', '6개월', '<p>본문</p>', ?, ?,
                    '2099-02-10', '2099-03-01', '2099-03-02', '2099-03-10', ?, ?, ?)
                """, start, end, publishStatus, actor, actor);
        return jdbc.queryForObject("SELECT MAX(id) FROM recruitments", Long.class);
    }

    private void apply(long recruitmentId) {
        long actor = members.findAll().get(0).getId();
        jdbc.update("""
                INSERT INTO application_forms (part, version_no, terms_version, content, saved_by)
                VALUES ('BACKEND', 1, 1, '{}', ?)
                """, actor);
        jdbc.update("""
                INSERT INTO applications (recruitment_id, member_id, form_id, generation, part, status)
                SELECT ?, ?, f.id, 15, 'BACKEND', 'SUBMITTED' FROM application_forms f
                """, recruitmentId, actor);
    }

    private String title(long id) {
        return jdbc.queryForObject("SELECT title FROM recruitments WHERE id=?", String.class, id);
    }

    private HttpResponse<String> put(long id, String payload) throws Exception {
        return send("PUT", PATH + "/" + id, payload);
    }

    private HttpResponse<String> putQuietly(long id, String payload) {
        try {
            return put(id, payload);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private HttpResponse<String> send(String method, String path, String payload) throws Exception {
        var publisher = payload == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(payload);
        var request = HttpRequest.newBuilder(uri(path)).method(method, publisher);
        if (payload != null) request.header("Content-Type", "application/json");
        if (csrf != null) request.header("X-CSRF-TOKEN", csrf);
        if (access != null) request.header("Authorization", "Bearer " + access);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode data(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(200);
        return body(response).path("data");
    }
}
