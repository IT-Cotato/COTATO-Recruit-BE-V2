package com.cotato.recruit.api.admin.content.dto;

import com.cotato.recruit.domain.content.service.FaqManagementService.CategoryInput;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

@Schema(description = "FAQ 구분 전체 저장. 배열에서 제외한 기존 구분과 소속 FAQ는 삭제된다.")
public record SaveFaqCategoriesRequest(
        @Schema(description = "최종 구분 목록. 배열 순서가 표시 순서이며 빈 배열은 전체 삭제")
        @NotNull List<@NotNull @Valid Item> categories
) {
    public List<CategoryInput> toInputs() {
        return categories.stream().map(item -> new CategoryInput(item.id(), item.name())).toList();
    }

    public record Item(
            @Schema(description = "기존 구분 ID. 새 구분은 생략하거나 null", example = "1")
            @Positive Long id,
            @Schema(description = "구분 이름. 공백만 입력 불가, 최대 30자", example = "공통 질문")
            @NotBlank @Size(max = 30) String name
    ) {}
}
