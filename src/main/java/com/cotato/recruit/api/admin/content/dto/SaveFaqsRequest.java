package com.cotato.recruit.api.admin.content.dto;

import com.cotato.recruit.domain.content.service.FaqManagementService.FaqInput;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

@Schema(description = "선택한 구분의 FAQ 전체 저장. 배열에서 제외한 기존 FAQ는 삭제된다.")
public record SaveFaqsRequest(
        @Schema(description = "최종 FAQ 목록. 배열 순서가 표시 순서이며 빈 배열은 해당 구분 FAQ 전체 삭제")
        @NotNull List<@NotNull @Valid Item> faqs
) {
    public List<FaqInput> toInputs() {
        return faqs.stream().map(item -> new FaqInput(item.id(), item.question(), item.answer())).toList();
    }

    public record Item(
            @Schema(description = "현재 구분에 속한 기존 FAQ ID. 새 FAQ는 생략하거나 null", example = "1")
            @Positive Long id,
            @Schema(description = "질문. 공백만 입력 불가, 최대 80자", example = "지원 자격이 궁금해요.")
            @NotBlank @Size(max = 80) String question,
            @Schema(description = "답변. 공백만 입력 불가, 최대 1,000자. 줄바꿈을 보존하는 일반 텍스트",
                    example = "모집 공고의 지원 자격을 확인해 주세요.")
            @NotBlank @Size(max = 1000) String answer
    ) {}
}
