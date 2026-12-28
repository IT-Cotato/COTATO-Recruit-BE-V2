package com.cotato.recruit.domain.recruitment.entity;

import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.DOCUMENT;
import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.END;
import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.FINAL;
import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.INTERVIEW_END;
import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.INTERVIEW_START;
import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.NOW;
import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.START;
import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.empty;
import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.publishable;
import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.schedule;
import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cotato.recruit.domain.recruitment.enums.Part;
import com.cotato.recruit.domain.recruitment.enums.PublishStatus;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentType;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 공개 조건 검사와 임시저장 생성의 단위 테스트. DB 와 HTTP 는 다루지 않는다. */
class RecruitmentDetailsTest {

    @Test
    @DisplayName("값이 모두 있고 일정 순서가 맞으면 공개할 수 있다")
    void completeAndOrderedDetailsCanBePublished() {
        // When / Then
        assertThatCode(() -> publishable().requirePublishable(NOW)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("공개할 때 비어 있는 항목이 있으면 그 항목을 알려 주며 거절한다")
    void publishingRequiresEveryValue() {
        // When / Then
        assertMissing(values(null, Part.BACKEND, "제목", "본문", START, FINAL), "기수");
        assertMissing(values(15, null, "제목", "본문", START, FINAL), "지원 파트");
        assertMissing(values(15, Part.BACKEND, "  ", "본문", START, FINAL), "공고 제목");
        assertMissing(values(15, Part.BACKEND, "제목", "  ", START, FINAL), "모집 상세");
        assertMissing(values(15, Part.BACKEND, "제목", "본문", null, FINAL), "서류 접수 시작");
        assertMissing(values(15, Part.BACKEND, "제목", "본문", START, null), "최종 합격 발표");
    }

    @Test
    @DisplayName("공개할 때 일정 순서가 어긋나면 거절한다")
    void publishingRejectsOutOfOrderSchedule() {
        // When / Then
        assertOutOfOrder(schedule(END, END, DOCUMENT, INTERVIEW_START, INTERVIEW_END, FINAL), NOW, "서류 접수 마감은");
        assertOutOfOrder(publishable(), END, "현재 시각 이후");
        assertOutOfOrder(schedule(START, END, END, INTERVIEW_START, INTERVIEW_END, FINAL), NOW, "서류 합격 발표는");
        assertOutOfOrder(schedule(START, END, DOCUMENT, INTERVIEW_START, INTERVIEW_START.minusDays(1), FINAL), NOW,
                "면접 종료일은");
        assertOutOfOrder(schedule(START, END, DOCUMENT, INTERVIEW_START, INTERVIEW_END,
                LocalDateTime.of(2027, 1, 24, 9, 0)), NOW, "최종 합격 발표는");
    }

    @Test
    @DisplayName("DB 에 저장되는 마이크로초까지 같은 접수 시작과 마감은 거절한다")
    void publishingComparesTimesAtStoredPrecision() {
        // Given: 차이가 100 나노초라 DATETIME(6) 에는 같은 값으로 저장된다.
        var start = END.plusNanos(100);
        var end = END.plusNanos(200);

        // When / Then
        assertOutOfOrder(schedule(start, end, DOCUMENT, INTERVIEW_START, INTERVIEW_END, FINAL), NOW, "서류 접수 마감은");
    }

    @Test
    @DisplayName("면접 날짜는 발표 일시의 한국 날짜와 비교한다")
    void interviewDatesAreComparedWithKoreanAnnouncementDates() {
        // Given: 01-20 15:00 UTC 는 한국 01-21 00:00 이므로 면접은 01-22 부터 가능하다.
        var midnight = LocalDateTime.of(2027, 1, 20, 15, 0);

        // When / Then
        assertOutOfOrder(schedule(START, END, midnight, LocalDate.of(2027, 1, 21), INTERVIEW_END, FINAL), NOW,
                "면접은 서류 합격 발표(01.21) 이후");
        assertThatCode(() -> schedule(START, END, midnight, LocalDate.of(2027, 1, 22), INTERVIEW_END, FINAL)
                .requirePublishable(NOW)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("면접은 하루만 진행해도 공개할 수 있다")
    void interviewMayStartAndEndOnTheSameDay() {
        // When / Then
        assertThatCode(() -> schedule(START, END, DOCUMENT, INTERVIEW_START, INTERVIEW_START, FINAL)
                .requirePublishable(NOW)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("임시저장은 비어 있어도 만들 수 있고 모집 구분은 정규 모집이 된다")
    void draftAcceptsEmptyValuesAndDefaultsToRegular() {
        // When
        var draft = Recruitment.create(empty(), PublishStatus.DRAFT, 1L, NOW);

        // Then
        assertThat(draft.getPublishStatus()).isEqualTo(PublishStatus.DRAFT);
        assertThat(draft.getRecruitmentType()).isEqualTo(RecruitmentType.REGULAR);
        assertThat(draft.getTitle()).isNull();
        assertThat(draft.getCreatedBy()).isOne();
        assertThat(draft.getUpdatedBy()).isOne();
    }

    private void assertMissing(RecruitmentDetails details, String message) {
        assertRejected(details, NOW, ErrorCode.RECRUITMENT_REQUIRED_VALUE, message);
    }

    private void assertOutOfOrder(RecruitmentDetails details, LocalDateTime now, String message) {
        assertRejected(details, now, ErrorCode.RECRUITMENT_INVALID_SCHEDULE, message);
    }

    private void assertRejected(RecruitmentDetails details, LocalDateTime now, ErrorCode code, String message) {
        assertThatThrownBy(() -> details.requirePublishable(now))
                .isInstanceOfSatisfying(RecruitException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code))
                .hasMessageContaining(message);
    }
}
