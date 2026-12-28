package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** 공고 목록·상세 API 를 HTTP 부터 DB 까지 확인한다. 상태 계산의 경계는 단위 테스트가 맡는다. */
@Tag("integration")
class AdminRecruitmentQueryIntegrationTest extends JwtHttpSupport {

    private static final String PATH = "/api/admin/recruitments";

    // 다음 테스트의 회원 삭제가 외래 키에 막히지 않게 지운다.
    @AfterEach
    void removeData() {
        jdbc.update("DELETE FROM applications");
        jdbc.update("DELETE FROM application_forms");
        jdbc.update("DELETE FROM recruitments");
    }

    @Test
    @DisplayName("목록은 상태별 건수와 함께 파트 순으로 돌려주고 삭제한 공고는 뺀다")
    void listReturnsCountsAndItemsInPartOrderWithoutDeleted() throws Exception {
        // Given
        String access = operator();
        long actor = actorId();
        long closed = insert(actor, "BACKEND", "PUBLISHED", "백엔드 마감", "2000-01-01", "2000-02-01");
        long scheduled = insert(actor, "PRODUCT_MANAGER", "PUBLISHED", "기획 예정", "2099-01-01", "2099-02-01");
        long open = insert(actor, "DESIGN", "PUBLISHED", "디자인 모집", "2000-01-01", "2099-02-01");
        long draft = insert(actor, null, "DRAFT", null, null, null);
        long deleted = insert(actor, "FRONTEND", "PUBLISHED", "삭제", "2000-01-01", "2099-02-01");
        jdbc.update("UPDATE recruitments SET deleted_at=UTC_TIMESTAMP(6) WHERE id=?", deleted);

        // When
        var data = data(fetch(PATH, access));

        // Then
        assertThat(ids(data)).containsExactly(scheduled, open, closed, draft);
        var summary = data.path("summary");
        assertThat(summary.path("totalCount").asLong()).isEqualTo(4);
        assertThat(summary.path("scheduledCount").asLong()).isOne();
        assertThat(summary.path("openCount").asLong()).isOne();
        assertThat(summary.path("closedCount").asLong()).isOne();
        assertThat(summary.path("draftCount").asLong()).isOne();
        var openItem = data.at("/content/1");
        assertThat(openItem.path("status").asString()).isEqualTo("OPEN");
        assertThat(openItem.path("daysLeft").asLong()).isPositive();
        assertThat(openItem.path("applicationEndAt").asString()).isEqualTo("2099-02-01T00:00:00Z");
        assertThat(openItem.path("createdByName").asString()).isNotBlank();
        assertThat(openItem.path("updatedByName").asString()).isNotBlank();
        var draftItem = data.at("/content/3");
        assertThat(draftItem.path("status").asString()).isEqualTo("DRAFT");
        assertThat(draftItem.path("daysLeft").isNull()).isTrue();
        assertThat(draftItem.path("applicationEndAt").isNull()).isTrue();
    }

    @Test
    @DisplayName("파트, 상태, 기수, 제목 조건은 함께 적용하고 건수는 바꾸지 않는다")
    void conditionsAreCombinedWithoutChangingCounts() throws Exception {
        // Given
        String access = operator();
        long actor = actorId();
        long regular = insert(actor, "BACKEND", "PUBLISHED", "Backend 정규", "2000-01-01", "2000-02-01");
        long additional = insert(actor, "BACKEND", "PUBLISHED", "BACKEND 추가", "2000-01-01", "2099-02-01");
        long previous = insert(actor, "BACKEND", "PUBLISHED", "backend 지난 기수", "2000-01-01", "2000-02-01");
        jdbc.update("UPDATE recruitments SET generation=14 WHERE id=?", previous);
        insert(actor, "DESIGN", "PUBLISHED", "Design", "2000-01-01", "2099-02-01");

        // When / Then
        assertThat(ids(data(fetch(PATH + "?part=BACKEND", access)))).containsExactly(regular, additional, previous);
        assertThat(ids(data(fetch(PATH + "?part=BACKEND&generation=15", access)))).containsExactly(regular, additional);
        assertThat(ids(data(fetch(PATH + "?part=BACKEND&generation=15&status=OPEN&keyword=%20backend%20", access))))
                .containsExactly(additional);
        var none = data(fetch(PATH + "?keyword=none", access));
        assertThat(ids(none)).isEmpty();
        assertThat(none.at("/summary/totalCount").asLong()).isEqualTo(4);
    }

    @Test
    @DisplayName("지원자 수는 제출한 지원서만 센다")
    void applicantCountIncludesOnlySubmittedApplications() throws Exception {
        // Given
        String access = operator();
        long actor = actorId();
        long recruitment = insert(actor, "BACKEND", "PUBLISHED", "백엔드", "2000-01-01", "2099-02-01");
        long other = insert(actor, "DESIGN", "PUBLISHED", "디자인", "2000-01-01", "2099-02-01");
        jdbc.update("""
                INSERT INTO application_forms (part, version_no, terms_version, content, saved_by)
                VALUES ('BACKEND', 1, 1, '{}', ?)
                """, actor);
        apply(recruitment, "first", "SUBMITTED");
        apply(recruitment, "second", "SUBMITTED");
        apply(recruitment, "third", "DRAFT");

        // When
        var list = data(fetch(PATH, access));
        var detail = data(fetch(PATH + "/" + recruitment, access));

        // Then
        assertThat(ids(list)).containsExactly(other, recruitment);
        assertThat(list.at("/content/0/applicantCount").asLong()).isZero();
        assertThat(list.at("/content/1/applicantCount").asLong()).isEqualTo(2);
        assertThat(detail.path("applicantCount").asLong()).isEqualTo(2);
    }

    @Test
    @DisplayName("상세는 등록한 입력값을 돌려주고 일시는 UTC 다")
    void detailReturnsSavedValuesInUtc() throws Exception {
        // Given
        String access = operator();
        long id = insert(actorId(), "BACKEND", "PUBLISHED", "백엔드", "2099-01-01", "2099-02-01");

        // When
        var detail = data(fetch(PATH + "/" + id, access));

        // Then
        assertThat(detail.path("recruitmentId").asString()).isEqualTo(Long.toString(id));
        assertThat(detail.path("generation").asInt()).isEqualTo(15);
        assertThat(detail.path("title").asString()).isEqualTo("백엔드");
        assertThat(detail.path("regularSession").asString()).isEqualTo("매주 금요일");
        assertThat(detail.path("content").asString()).isEqualTo("<p>본문</p>");
        assertThat(detail.path("applicationStartAt").asString()).isEqualTo("2099-01-01T00:00:00Z");
        assertThat(detail.path("interviewStartDate").asString()).isEqualTo("2099-03-01");
        assertThat(detail.path("status").asString()).isEqualTo("SCHEDULED");
        assertThat(detail.path("closedEarly").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("없거나 삭제한 공고는 404, 잘못된 조회 조건은 400 이다")
    void unknownRecruitmentAndInvalidConditionsAreRejected() throws Exception {
        // Given
        String access = operator();
        long deleted = insert(actorId(), "BACKEND", "PUBLISHED", "삭제", "2000-01-01", "2099-02-01");
        jdbc.update("UPDATE recruitments SET deleted_at=UTC_TIMESTAMP(6) WHERE id=?", deleted);

        // When / Then
        error(fetch(PATH + "/999999", access), 404, "RECRUITMENT-003");
        error(fetch(PATH + "/" + deleted, access), 404, "RECRUITMENT-003");
        error(fetch(PATH + "/abc", access), 400, "COMMON-001");
        error(fetch(PATH + "?status=ENDED", access), 400, "COMMON-001");
        error(fetch(PATH + "?part=ALL", access), 400, "COMMON-001");
    }

    @Test
    @DisplayName("로그인과 운영진 권한이 없으면 조회할 수 없다")
    void onlyActiveOperatorsCanRead() throws Exception {
        // When / Then
        error(fetch(PATH, null), 401, "AUTH-001");
        error(fetch(PATH + "/1", null), 401, "AUTH-001");
        login(NONE);
        String access = exchange(csrf());
        error(fetch(PATH, access), 403, "AUTH-002");
        error(fetch(PATH + "/1", access), 403, "AUTH-002");
        jdbc.update("UPDATE members SET role='ADMIN', status='BLOCKED'");
        error(fetch(PATH, access), 403, "AUTH-004");
    }

    @Test
    @DisplayName("문서 그룹의 조회 API 에 Bearer 인증이 표시된다")
    void swaggerGroupDescribesBearerProtectedQueries() throws Exception {
        // When
        var paths = body(get("/v3/api-docs/admin-recruitments")).path("paths");

        // Then
        for (var operation : List.of(paths.path(PATH).path("get"), paths.path(PATH + "/{recruitmentId}").path("get"))) {
            assertThat(operation.at("/security/0/bearerAuth").isArray()).isTrue();
            assertThat(operation.path("responses").propertyNames()).contains("200", "401", "403", "503");
        }
    }

    private String operator() throws Exception {
        login(NONE);
        String access = exchange(csrf());
        jdbc.update("UPDATE members SET role='ADMIN'");
        return access;
    }

    private long actorId() {
        return members.findAll().get(0).getId();
    }

    // 지난 일정과 진행 중인 일정은 등록 API 로 만들 수 없어 직접 넣는다. 날짜는 UTC 자정이다.
    private long insert(long actor, String part, String publishStatus, String title, String start, String end) {
        boolean draft = "DRAFT".equals(publishStatus);
        jdbc.update("""
                INSERT INTO recruitments (generation, part, recruitment_type, title, regular_session, activity_period,
                    content, application_start_at, application_end_at, document_result_at, interview_start_date,
                    interview_end_date, final_result_at, publish_status, created_by, updated_by)
                VALUES (?, ?, 'REGULAR', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, draft ? null : 15, part, title, draft ? null : "매주 금요일", draft ? null : "6개월",
                draft ? null : "<p>본문</p>", start, end, draft ? null : "2099-02-10",
                draft ? null : "2099-03-01", draft ? null : "2099-03-02", draft ? null : "2099-03-10",
                publishStatus, actor, actor);
        return jdbc.queryForObject("SELECT MAX(id) FROM recruitments", Long.class);
    }

    private void apply(long recruitmentId, String googleSub, String status) {
        jdbc.update("""
                INSERT INTO members (google_sub, email, created_at, updated_at)
                VALUES (?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, googleSub, googleSub + "@example.com");
        jdbc.update("""
                INSERT INTO applications (recruitment_id, member_id, form_id, generation, part, status)
                SELECT ?, m.id, f.id, 15, 'BACKEND', ? FROM members m, application_forms f WHERE m.google_sub = ?
                """, recruitmentId, status, googleSub);
    }

    private HttpResponse<String> fetch(String path, String access) throws Exception {
        var request = HttpRequest.newBuilder(uri(path)).GET();
        if (access != null) request.header("Authorization", "Bearer " + access);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode data(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(200);
        return body(response).path("data");
    }

    private List<Long> ids(JsonNode data) {
        var ids = new ArrayList<Long>();
        data.path("content").forEach(item -> ids.add(item.path("recruitmentId").asLong()));
        return ids;
    }
}
