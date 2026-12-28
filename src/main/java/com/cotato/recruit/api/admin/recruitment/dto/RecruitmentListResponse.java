package com.cotato.recruit.api.admin.recruitment.dto;

import com.cotato.recruit.domain.recruitment.enums.Part;
import com.cotato.recruit.domain.recruitment.enums.PublishStatus;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentStatus;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentType;
import com.cotato.recruit.domain.recruitment.service.RecruitmentQueryService;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/** 공고 목록 화면의 응답. 본문 같은 상세 내용은 담지 않는다. */
public record RecruitmentListResponse(
        @Schema(description = "삭제하지 않은 전체 공고 기준 건수. 검색·필터와 무관하다.")
        RecruitmentQueryService.Summary summary,
        @Schema(description = "조건에 맞는 공고. 파트 순, 같은 파트는 등록 순") List<Item> content
) {
    @Schema(name = "AdminRecruitmentListItem")
    public record Item(
            @Schema(description = "문자열 공고 ID", example = "1") String recruitmentId,
            @Schema(description = "기수", example = "15") Integer generation,
            @Schema(description = "지원 파트") Part part,
            @Schema(description = "모집 구분") RecruitmentType recruitmentType,
            @Schema(description = "공고 제목") String title,
            @Schema(description = "게시 설정") PublishStatus publishStatus,
            @Schema(description = "조회 시점의 모집 상태") RecruitmentStatus status,
            @Schema(description = "모집 중일 때 접수 마감까지 남은 날 수(한국 날짜 기준)", example = "20") Long daysLeft,
            @Schema(description = "조기 마감한 공고인지") boolean closedEarly,
            @Schema(description = "서류 접수 마감(UTC)") OffsetDateTime applicationEndAt,
            @Schema(description = "제출한 지원서 수", example = "24") long applicantCount,
            @Schema(description = "등록 일시(UTC)") OffsetDateTime createdAt,
            @Schema(description = "등록자 표시 이름") String createdByName,
            @Schema(description = "최종 수정 일시(UTC)") OffsetDateTime updatedAt,
            @Schema(description = "최종 수정자 표시 이름") String updatedByName
    ) {
        static Item from(RecruitmentQueryService.View view) {
            var r = view.recruitment();
            return new Item(r.getId().toString(), r.getGeneration(), r.getPart(), r.getRecruitmentType(),
                    r.getTitle(), r.getPublishStatus(), view.status(), view.daysLeft(), r.isClosedEarly(),
                    utc(r.getApplicationEndAt()), view.applicantCount(), utc(r.getCreatedAt()), view.createdByName(),
                    utc(r.getUpdatedAt()), view.updatedByName());
        }

        private static OffsetDateTime utc(LocalDateTime value) {
            return value == null ? null : value.atOffset(ZoneOffset.UTC);
        }
    }

    public static RecruitmentListResponse from(RecruitmentQueryService.ListResult result) {
        return new RecruitmentListResponse(result.summary(), result.views().stream().map(Item::from).toList());
    }
}
