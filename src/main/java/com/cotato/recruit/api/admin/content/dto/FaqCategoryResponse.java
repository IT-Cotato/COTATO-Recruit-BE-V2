package com.cotato.recruit.api.admin.content.dto;

import com.cotato.recruit.domain.content.service.FaqManagementService.CategoryView;
import io.swagger.v3.oas.annotations.media.Schema;

public record FaqCategoryResponse(
        @Schema(description = "구분 ID", example = "1") Long id,
        @Schema(description = "구분 이름", example = "공통 질문") String name,
        @Schema(description = "표시 순서. 0부터 시작", example = "0") int sortOrder,
        @Schema(description = "구분에 속한 FAQ 개수", example = "2") long faqCount
) {
    public static FaqCategoryResponse from(CategoryView category) {
        return new FaqCategoryResponse(category.id(), category.name(), category.sortOrder(), category.faqCount());
    }
}
