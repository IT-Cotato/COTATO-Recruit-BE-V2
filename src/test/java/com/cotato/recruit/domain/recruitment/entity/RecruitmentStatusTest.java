package com.cotato.recruit.domain.recruitment.entity;

import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.END;
import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.START;
import static com.cotato.recruit.fixture.RecruitmentFixture.draft;
import static com.cotato.recruit.fixture.RecruitmentFixture.published;
import static org.assertj.core.api.Assertions.assertThat;

import com.cotato.recruit.domain.recruitment.entity.Recruitment.RecruitmentStatus;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 모집 상태와 D-N 계산의 단위 테스트. DB 와 HTTP 는 다루지 않는다. */
class RecruitmentStatusTest {

    @Test
    @DisplayName("접수 시작 전이면 모집 예정, 시작 시각부터 모집 중, 마감 시각이 되면 마감이다")
    void statusFollowsApplicationPeriodIncludingBoundaries() {
        // Given
        var recruitment = published();

        // When / Then
        assertThat(recruitment.statusAt(START.minusSeconds(1))).isEqualTo(RecruitmentStatus.SCHEDULED);
        assertThat(recruitment.statusAt(START)).isEqualTo(RecruitmentStatus.OPEN);
        assertThat(recruitment.statusAt(END.minusSeconds(1))).isEqualTo(RecruitmentStatus.OPEN);
        assertThat(recruitment.statusAt(END)).isEqualTo(RecruitmentStatus.CLOSED);
    }

    @Test
    @DisplayName("임시저장은 일정이 비어 있어도 임시저장 상태이고 D-N 이 없다")
    void draftKeepsDraftStatus() {
        // When / Then
        assertThat(draft().statusAt(START)).isEqualTo(RecruitmentStatus.DRAFT);
        assertThat(draft().daysLeftAt(START)).isEmpty();
    }

    @Test
    @DisplayName("조기 마감한 공고는 접수 기간이어도 마감이다")
    void closedEarlyRecruitmentIsClosedDuringPeriod() {
        // Given
        var recruitment = published();
        ReflectionTestUtils.setField(recruitment, "closedEarlyAt", START);

        // When / Then
        assertThat(recruitment.statusAt(START.plusDays(1))).isEqualTo(RecruitmentStatus.CLOSED);
        assertThat(recruitment.isClosedEarly()).isTrue();
        assertThat(recruitment.daysLeftAt(START.plusDays(1))).isEmpty();
    }

    @Test
    @DisplayName("D-N 은 모집 중일 때만 있고 한국 날짜로 센다")
    void daysLeftIsCountedByKoreanDates() {
        // Given: 마감 01-16 00:00 UTC 는 한국 01-16 09:00 이다.
        var recruitment = published();

        // When / Then: 01-13 14:59 UTC 는 한국 01-13, 15:00 UTC 는 한국 01-14 다.
        assertThat(recruitment.daysLeftAt(LocalDateTime.of(2027, 1, 13, 14, 59))).contains(3L);
        assertThat(recruitment.daysLeftAt(LocalDateTime.of(2027, 1, 13, 15, 0))).contains(2L);
        assertThat(recruitment.daysLeftAt(END.minusMinutes(1))).contains(0L);
        assertThat(recruitment.daysLeftAt(START.minusSeconds(1))).isEmpty();
        assertThat(recruitment.daysLeftAt(END)).isEmpty();
    }
}
