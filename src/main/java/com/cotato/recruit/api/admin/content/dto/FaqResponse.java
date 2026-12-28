package com.cotato.recruit.api.admin.content.dto;

import com.cotato.recruit.domain.content.entity.Faq;
import io.swagger.v3.oas.annotations.media.Schema;

public record FaqResponse(
        @Schema(description = "FAQ ID", example = "1") Long id,
        @Schema(description = "질문", example = "지원 자격이 궁금해요.") String question,
        @Schema(description = "답변. 줄바꿈을 포함하는 일반 텍스트", example = "모집 공고를 확인해 주세요.") String answer,
        @Schema(description = "구분 안의 표시 순서. 0부터 시작", example = "0") int sortOrder
) {
    public static FaqResponse from(Faq faq) {
        return new FaqResponse(faq.getId(), faq.getQuestion(), faq.getAnswer(), faq.getSortOrder());
    }
}
