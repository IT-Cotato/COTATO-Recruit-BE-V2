package com.cotato.recruit.api.admin.recruitment.dto;

import com.cotato.recruit.domain.recruitment.entity.Part;
import com.cotato.recruit.domain.recruitment.entity.Recruitment.PublishStatus;
import com.cotato.recruit.domain.recruitment.entity.Recruitment.RecruitmentType;
import com.cotato.recruit.domain.recruitment.entity.RecruitmentDetails;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * 공고 등록·임시저장 요청. 항상 지켜야 하는 길이와 범위만 여기서 검사한다.
 * 공개할 때만 필요한 필수값과 일정 순서는 {@link RecruitmentDetails} 가 검사한다.
 */
public record CreateRecruitmentRequest(
        @Schema(description = "PUBLISHED 공개 등록, DRAFT 임시저장", example = "PUBLISHED")
        @NotNull(message = "게시 설정을 선택해 주세요.") PublishStatus publishStatus,
        @Schema(description = "기수", example = "15")
        @Positive(message = "기수는 1 이상이어야 합니다.") Integer generation,
        @Schema(description = "지원 파트", example = "BACKEND") Part part,
        @Schema(description = "모집 구분. 생략하면 REGULAR", example = "REGULAR") RecruitmentType recruitmentType,
        @Schema(description = "공고 제목", example = "코테이토 15기 백엔드 파트 모집")
        @Size(max = 50, message = "공고 제목은 50자 이하여야 합니다.") String title,
        @Schema(description = "정기 세션", example = "매주 금요일 19시")
        @Size(max = 100, message = "정기 세션은 100자 이하여야 합니다.") String regularSession,
        @Schema(description = "활동 기간", example = "2027년 01월 ~ 2027년 06월")
        @Size(max = 100, message = "활동 기간은 100자 이하여야 합니다.") String activityPeriod,
        @Schema(description = "모집 상세 HTML")
        @Size(max = 100_000, message = "모집 상세가 너무 깁니다.") String content,
        @Schema(description = "서류 접수 시작. 시간대를 포함한다.", example = "2027-01-02T00:00:00+09:00")
        OffsetDateTime applicationStartAt,
        @Schema(description = "서류 접수 마감", example = "2027-01-16T23:59:00+09:00") OffsetDateTime applicationEndAt,
        @Schema(description = "서류 합격 발표", example = "2027-01-20T18:00:00+09:00") OffsetDateTime documentResultAt,
        @Schema(description = "면접 시작일(한국 날짜)", example = "2027-01-23") LocalDate interviewStartDate,
        @Schema(description = "면접 종료일(한국 날짜)", example = "2027-01-24") LocalDate interviewEndDate,
        @Schema(description = "최종 합격 발표", example = "2027-01-28T18:00:00+09:00") OffsetDateTime finalResultAt
) {

    public RecruitmentDetails toDetails() {
        return new RecruitmentDetails(generation, part, recruitmentType, title, regularSession, activityPeriod,
                content, utc(applicationStartAt), utc(applicationEndAt), utc(documentResultAt), interviewStartDate,
                interviewEndDate, utc(finalResultAt));
    }

    private static LocalDateTime utc(OffsetDateTime value) {
        return value == null ? null : value.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }
}
