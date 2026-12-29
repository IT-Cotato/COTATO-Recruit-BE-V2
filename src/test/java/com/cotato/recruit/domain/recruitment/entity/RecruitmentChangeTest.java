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
import static com.cotato.recruit.fixture.RecruitmentFixture.draft;
import static com.cotato.recruit.fixture.RecruitmentFixture.published;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cotato.recruit.domain.recruitment.enums.Part;
import com.cotato.recruit.domain.recruitment.enums.PublishStatus;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentStatus;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentType;
import com.cotato.recruit.fixture.RecruitmentDetailsFixture;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 공고 수정·조기 마감·다시 모집·삭제 규칙의 단위 테스트. DB 와 HTTP 는 다루지 않는다. */
class RecruitmentChangeTest {

    @Test
    @DisplayName("공개한 공고의 내용을 고치면 값과 수정자가 바뀐다")
    void publishedRecruitmentCanBeUpdated() {
        // Given
        var recruitment = published();

        // When
        recruitment.update(values(15, Part.BACKEND, "새 제목", "새 본문", START, FINAL), PublishStatus.PUBLISHED, 2L, NOW);

        // Then
        assertThat(recruitment.getTitle()).isEqualTo("새 제목");
        assertThat(recruitment.getUpdatedBy()).isEqualTo(2L);
        assertThat(recruitment.getCreatedBy()).isOne();
    }

    @Test
    @DisplayName("공개한 공고는 비공개로 되돌리거나 기수, 파트, 모집 구분을 바꿀 수 없다")
    void publishedRecruitmentKeepsFixedValues() {
        // Given
        var recruitment = published();

        // When / Then
        assertNotAllowed(() -> recruitment.update(publishable(), PublishStatus.DRAFT, 2L, NOW));
        assertNotAllowed(() -> recruitment.update(values(16, Part.BACKEND, "제목", "본문", START, FINAL),
                PublishStatus.PUBLISHED, 2L, NOW));
        assertNotAllowed(() -> recruitment.update(values(15, Part.DESIGN, "제목", "본문", START, FINAL),
                PublishStatus.PUBLISHED, 2L, NOW));
        assertNotAllowed(() -> recruitment.update(RecruitmentDetailsFixture.of(RecruitmentType.ADDITIONAL),
                PublishStatus.PUBLISHED, 2L, NOW));
        assertThat(recruitment.getUpdatedBy()).isOne();
    }

    @Test
    @DisplayName("접수가 끝난 공고는 마감을 그대로 두면 발표일을 고칠 수 있다")
    void announcementDateCanChangeAfterDeadline() {
        // Given
        var recruitment = published();
        var later = FINAL.plusDays(3);

        // When
        recruitment.update(schedule(START, END, DOCUMENT, INTERVIEW_START, INTERVIEW_END, later),
                PublishStatus.PUBLISHED, 2L, END.plusDays(1));

        // Then
        assertThat(recruitment.getFinalResultAt()).isEqualTo(later);
    }

    @Test
    @DisplayName("접수 마감을 바꿀 때는 새 마감이 현재 이후여야 한다")
    void changedDeadlineMustBeInTheFuture() {
        // Given
        var recruitment = published();
        var now = END.plusDays(1);

        // When / Then
        assertThatThrownBy(() -> recruitment.update(
                schedule(START, END.plusHours(1), DOCUMENT, INTERVIEW_START, INTERVIEW_END, FINAL),
                PublishStatus.PUBLISHED, 2L, now)).hasMessageContaining("현재 시각 이후");
        assertThat(recruitment.getApplicationEndAt()).isEqualTo(END);
        recruitment.update(schedule(START, END.plusDays(2), DOCUMENT, INTERVIEW_START, INTERVIEW_END, FINAL),
                PublishStatus.PUBLISHED, 2L, now);
        assertThat(recruitment.statusAt(now)).isEqualTo(RecruitmentStatus.OPEN);
    }

    @Test
    @DisplayName("임시저장은 파트를 바꿔 가며 이어 쓰고, 공개할 때는 전체 검사를 한다")
    void draftCanBeCompletedAndPublished() {
        // Given
        var recruitment = draft();
        recruitment.update(empty(), PublishStatus.DRAFT, 2L, NOW);

        // When / Then
        assertThatThrownBy(() -> recruitment.update(empty(), PublishStatus.PUBLISHED, 2L, NOW))
                .isInstanceOfSatisfying(RecruitException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.RECRUITMENT_REQUIRED_VALUE));
        assertThatThrownBy(() -> recruitment.update(publishable(), PublishStatus.PUBLISHED, 2L, END))
                .hasMessageContaining("현재 시각 이후");
        recruitment.update(publishable(), PublishStatus.PUBLISHED, 2L, NOW);
        assertThat(recruitment.getPublishStatus()).isEqualTo(PublishStatus.PUBLISHED);
        assertThat(recruitment.getPart()).isEqualTo(Part.BACKEND);
    }

    @Test
    @DisplayName("모집 중인 공고만 조기 마감할 수 있다")
    void onlyOpenRecruitmentCanBeClosedEarly() {
        // Given
        var recruitment = published();

        // When / Then
        assertNotAllowed(() -> recruitment.closeEarly(2L, NOW));
        assertNotAllowed(() -> recruitment.closeEarly(2L, END));
        assertNotAllowed(() -> draft().closeEarly(2L, START));
        recruitment.closeEarly(2L, START);
        assertThat(recruitment.statusAt(START)).isEqualTo(RecruitmentStatus.CLOSED);
        assertNotAllowed(() -> recruitment.closeEarly(2L, START));
    }

    @Test
    @DisplayName("조기 마감한 공고는 접수 마감 전에만 다시 모집할 수 있다")
    void closedEarlyRecruitmentReopensBeforeDeadline() {
        // Given
        var recruitment = published();
        assertNotAllowed(() -> recruitment.reopen(2L, START));
        recruitment.closeEarly(2L, START);

        // When / Then
        assertNotAllowed(() -> recruitment.reopen(2L, END));
        recruitment.reopen(3L, END.minusSeconds(1));
        assertThat(recruitment.statusAt(END.minusSeconds(1))).isEqualTo(RecruitmentStatus.OPEN);
        assertThat(recruitment.getUpdatedBy()).isEqualTo(3L);
    }

    @Test
    @DisplayName("삭제하면 삭제 시각과 수정자를 남긴다")
    void deletionRecordsTimeAndActor() {
        // Given
        var recruitment = published();

        // When
        recruitment.delete(2L, START);

        // Then
        assertThat(recruitment.getDeletedAt()).isEqualTo(START);
        assertThat(recruitment.getUpdatedBy()).isEqualTo(2L);
    }

    private void assertNotAllowed(ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOfSatisfying(RecruitException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.RECRUITMENT_NOT_ALLOWED));
    }
}
