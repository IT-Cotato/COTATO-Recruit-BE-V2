package com.cotato.recruit.api.content.dto;

import com.cotato.recruit.domain.content.entity.Faq;
import com.cotato.recruit.domain.content.service.FaqQueryService.CategoryView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "공개 FAQ 구분. FAQ가 있는 구분만 표시 순서대로 반환")
public record PublicFaqCategoryResponse(
        @Schema(description = "구분 ID", example = "1") Long id,
        @Schema(description = "관리자가 저장한 구분 이름", example = "공통 질문") String name,
        @Schema(description = "구분 표시 순서. 0부터 시작", example = "0") int sortOrder,
        @Schema(description = "구분에 속한 FAQ. 저장된 표시 순서대로 반환") List<Item> faqs
) {
    public static PublicFaqCategoryResponse from(CategoryView category) {
        return new PublicFaqCategoryResponse(category.id(), category.name(), category.sortOrder(),
                category.faqs().stream().map(Item::from).toList());
    }

    public record Item(
            @Schema(description = "FAQ ID", example = "1") Long id,
            @Schema(description = "질문", example = "지원 자격이 궁금해요.") String question,
            @Schema(description = "답변. 줄바꿈을 보존하는 일반 텍스트", example = "모집 공고를 확인해 주세요.") String answer,
            @Schema(description = "구분 안의 표시 순서. 0부터 시작", example = "0") int sortOrder
    ) {
        public static Item from(Faq faq) {
            return new Item(faq.getId(), faq.getQuestion(), faq.getAnswer(), faq.getSortOrder());
        }
    }
}
