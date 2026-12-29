package com.cotato.recruit.api.auth;

import static com.cotato.recruit.support.StubGoogleProvider.Fault.NONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 공고 등록 API 를 HTTP 부터 DB 까지 확인한다. 검증 규칙의 세부 경우는 단위 테스트가 맡는다. */
@Tag("integration")
class AdminRecruitmentIntegrationTest extends JwtHttpSupport {

    private static final String PATH = "/api/admin/recruitments";

    // 접수 마감이 현재 이후여야 하므로 먼 미래를 쓴다.
    private static final String PUBLISHED = """
            {"publishStatus":"PUBLISHED","generation":15,"part":"BACKEND","title":"15기 백엔드 모집",
             "regularSession":"매주 금요일 19시","activityPeriod":"6개월","content":"<p>모집 상세</p>",
             "applicationStartAt":"2099-01-02T00:00:00+09:00","applicationEndAt":"2099-01-16T23:59:00+09:00",
             "documentResultAt":"2099-01-20T18:00:00+09:00","interviewStartDate":"2099-01-23",
             "interviewEndDate":"2099-01-24","finalResultAt":"2099-01-28T18:00:00+09:00"}
            """;

    // 다음 테스트의 회원 삭제가 공고의 외래 키에 막히지 않게 지운다.
    @AfterEach
    void removeRecruitments() {
        jdbc.update("DELETE FROM recruitments");
    }

    @Test
    @DisplayName("운영진이 공개 등록하면 일시를 UTC 로 저장하고 201 을 돌려준다")
    void operatorPublishesRecruitmentAndTimesAreStoredInUtc() throws Exception {
        // Given
        var session = operator();

        // When
        var response = create(PUBLISHED, session.csrf(), session.access());

        // Then
        assertThat(response.statusCode()).isEqualTo(201);
        long id = body(response).at("/data/recruitmentId").asLong();
        assertThat(body(response).at("/data/publishStatus").asString()).isEqualTo("PUBLISHED");
        var row = jdbc.queryForMap("""
                SELECT generation, part, recruitment_type, publish_status, version, created_by, updated_by,
                       DATE_FORMAT(application_start_at, '%Y-%m-%d %H:%i') AS start_at,
                       DATE_FORMAT(interview_start_date, '%Y-%m-%d') AS interview
                FROM recruitments WHERE id = ?
                """, id);
        long actor = members.findAll().get(0).getId();
        assertThat(row).containsEntry("generation", 15).containsEntry("part", "BACKEND")
                .containsEntry("recruitment_type", "REGULAR").containsEntry("publish_status", "PUBLISHED")
                .containsEntry("version", 0L).containsEntry("created_by", actor).containsEntry("updated_by", actor)
                .containsEntry("start_at", "2099-01-01 15:00").containsEntry("interview", "2099-01-23");
    }

    @Test
    @DisplayName("임시저장은 필수값이나 일정 순서가 맞지 않아도 저장한다")
    void draftIsSavedWithoutRequiredValuesOrScheduleOrder() throws Exception {
        // Given
        var session = operator();

        // When / Then
        assertThat(create("{\"publishStatus\":\"DRAFT\"}", session.csrf(), session.access()).statusCode())
                .isEqualTo(201);
        assertThat(create("""
                {"publishStatus":"DRAFT","applicationStartAt":"2099-02-01T00:00:00Z",
                 "applicationEndAt":"2099-01-01T00:00:00Z"}
                """, session.csrf(), session.access()).statusCode()).isEqualTo(201);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recruitments WHERE publish_status='DRAFT'", Long.class))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("공개 등록에 빠진 값이나 순서 오류가 있으면 저장하지 않는다")
    void publishingReportsMissingValuesAndScheduleOrder() throws Exception {
        // Given
        var session = operator();

        // When / Then
        var missing = create("{\"publishStatus\":\"PUBLISHED\"}", session.csrf(), session.access());
        error(missing, 400, "RECRUITMENT-001");
        assertThat(body(missing).path("message").asString()).isEqualTo("기수를 입력해 주세요.");
        var disordered = create(PUBLISHED.replace("2099-01-23", "2099-01-20"), session.csrf(), session.access());
        error(disordered, 400, "RECRUITMENT-002");
        assertThat(body(disordered).path("message").asString())
                .isEqualTo("면접은 서류 합격 발표(01.20) 이후로 설정해 주세요.");
        assertThat(count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}",
            "{\"publishStatus\":\"UNKNOWN\"}",
            "{\"publishStatus\":\"DRAFT\",\"part\":\"ALL\"}",
            "{\"publishStatus\":\"DRAFT\",\"generation\":0}",
            "{\"publishStatus\":\"DRAFT\",\"title\":\"123456789012345678901234567890123456789012345678901\"}",
            "{\"publishStatus\":\"DRAFT\",\"applicationStartAt\":\"2099-01-01T00:00:00\"}"})
    @DisplayName("길이·범위·형식이 틀리면 임시저장도 거절한다")
    void invalidInputIsRejectedEvenForDrafts(String invalid) throws Exception {
        // Given
        var session = operator();

        // When / Then
        error(create(invalid, session.csrf(), session.access()), 400, "COMMON-001");

        assertThat(count()).isZero();
    }

    @Test
    @DisplayName("로그인, 운영진 권한, CSRF 토큰이 없으면 등록할 수 없다")
    void onlyOperatorsWithCsrfTokenCanCreate() throws Exception {
        // When / Then
        error(create(PUBLISHED, csrf(), null), 401, "AUTH-001");
        login(NONE);
        String csrf = csrf();
        String access = exchange(csrf);
        error(create(PUBLISHED, csrf, access), 403, "AUTH-002");
        jdbc.update("UPDATE members SET role='ADMIN'");
        error(create(PUBLISHED, null, access), 403, "AUTH-005");
        jdbc.update("UPDATE members SET status='BLOCKED'");
        error(create(PUBLISHED, csrf, access), 403, "AUTH-004");
        assertThat(count()).isZero();
    }

    @Test
    @DisplayName("문서 그룹에 Bearer 인증이 필요한 등록 API 가 보인다")
    void swaggerGroupDescribesBearerProtectedCreation() throws Exception {
        // When
        var spec = body(get("/v3/api-docs/admin-recruitments"));

        // Then
        assertThat(spec.path("paths").propertyNames()).containsExactlyInAnyOrder(PATH, PATH + "/{recruitmentId}",
                PATH + "/{recruitmentId}/close", PATH + "/{recruitmentId}/reopen");
        var operation = spec.path("paths").path(PATH).path("post");
        assertThat(operation.at("/security/0/bearerAuth").isArray()).isTrue();
        assertThat(operation.path("responses").propertyNames()).contains("201", "400", "401", "403", "503");
    }

    @Test
    @DisplayName("제목이 정확히 50자이면 저장한다")
    void titleOfMaximumLengthIsAccepted() throws Exception {
        // Given
        var session = operator();
        String title = "가".repeat(50);

        // When
        var response = create(PUBLISHED.replace("15기 백엔드 모집", title), session.csrf(), session.access());

        // Then
        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT title FROM recruitments", String.class)).isEqualTo(title);
    }

    private record Session(String csrf, String access) {}

    private Session operator() throws Exception {
        login(NONE);
        String csrf = csrf();
        String access = exchange(csrf);
        jdbc.update("UPDATE members SET role='ADMIN'");
        return new Session(csrf, access);
    }

    private long count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM recruitments", Long.class);
    }

    private HttpResponse<String> create(String payload, String csrf, String access) throws Exception {
        var request = HttpRequest.newBuilder(uri(PATH)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload));
        if (csrf != null) request.header("X-CSRF-TOKEN", csrf);
        if (access != null) request.header("Authorization", "Bearer " + access);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
