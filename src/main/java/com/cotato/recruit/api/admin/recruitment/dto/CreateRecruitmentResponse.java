package com.cotato.recruit.api.admin.recruitment.dto;

import com.cotato.recruit.domain.recruitment.entity.Recruitment;
import com.cotato.recruit.domain.recruitment.enums.PublishStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/** 저장한 공고를 가리키는 값만 돌려준다. 공고 내용은 상세 조회 API 가 맡는다. */
public record CreateRecruitmentResponse(
        @Schema(description = "문자열 공고 ID", example = "1") String recruitmentId,
        @Schema(description = "저장된 게시 설정") PublishStatus publishStatus
) {

    public static CreateRecruitmentResponse from(Recruitment recruitment) {
        return new CreateRecruitmentResponse(recruitment.getId().toString(), recruitment.getPublishStatus());
    }
}
