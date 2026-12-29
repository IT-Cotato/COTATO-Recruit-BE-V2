package com.cotato.recruit.api.admin.recruitment.dto;

import com.cotato.recruit.domain.recruitment.enums.Part;
import com.cotato.recruit.domain.recruitment.enums.PublishStatus;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentStatus;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentType;
import com.cotato.recruit.domain.recruitment.service.RecruitmentQueryService;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** 공고 수정 화면을 채우는 상세 응답. 임시저장 공고는 입력값이 비어 있을 수 있다. */
public record RecruitmentDetailResponse(
        @Schema(description = "문자열 공고 ID", example = "1") String recruitmentId,
        @Schema(description = "기수", example = "15") Integer generation,
        @Schema(description = "지원 파트") Part part,
        @Schema(description = "모집 구분") RecruitmentType recruitmentType,
        @Schema(description = "공고 제목") String title,
        @Schema(description = "정기 세션") String regularSession,
        @Schema(description = "활동 기간") String activityPeriod,
        @Schema(description = "모집 상세 HTML. 서버에서 걸러내지 않은 값이다.") String content,
        @Schema(description = "서류 접수 시작(UTC)") OffsetDateTime applicationStartAt,
        @Schema(description = "서류 접수 마감(UTC)") OffsetDateTime applicationEndAt,
        @Schema(description = "서류 합격 발표(UTC)") OffsetDateTime documentResultAt,
        @Schema(description = "면접 시작일(한국 날짜)") LocalDate interviewStartDate,
        @Schema(description = "면접 종료일(한국 날짜)") LocalDate interviewEndDate,
        @Schema(description = "최종 합격 발표(UTC)") OffsetDateTime finalResultAt,
        @Schema(description = "게시 설정") PublishStatus publishStatus,
        @Schema(description = "조회 시점의 모집 상태") RecruitmentStatus status,
        @Schema(description = "모집 중일 때 접수 마감까지 남은 날 수") Long daysLeft,
        @Schema(description = "조기 마감한 공고인지") boolean closedEarly,
        @Schema(description = "제출한 지원서 수") long applicantCount,
        @Schema(description = "수정할 때 함께 보내는 값", example = "0") long version
) {

    public static RecruitmentDetailResponse from(RecruitmentQueryService.View view) {
        var r = view.recruitment();
        return new RecruitmentDetailResponse(r.getId().toString(), r.getGeneration(), r.getPart(),
                r.getRecruitmentType(), r.getTitle(), r.getRegularSession(), r.getActivityPeriod(), r.getContent(),
                utc(r.getApplicationStartAt()), utc(r.getApplicationEndAt()), utc(r.getDocumentResultAt()),
                r.getInterviewStartDate(), r.getInterviewEndDate(), utc(r.getFinalResultAt()), r.getPublishStatus(),
                view.status(), view.daysLeft(), r.isClosedEarly(), view.applicantCount(), r.getVersion());
    }

    private static OffsetDateTime utc(LocalDateTime value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }
}
