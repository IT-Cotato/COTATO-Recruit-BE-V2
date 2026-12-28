package com.cotato.recruit.domain.content.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cotato.recruit.api.content.dto.PublicFaqCategoryResponse;
import com.cotato.recruit.domain.content.entity.Faq;
import com.cotato.recruit.domain.content.entity.FaqCategory;
import com.cotato.recruit.domain.content.repository.FaqRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class FaqQueryServiceTest {

    private final FaqRepository faqs = mock(FaqRepository.class);
    private final FaqQueryService service = new FaqQueryService(faqs);

    @Test
    void noFaqsReturnsEmptyListRatherThanPlaceholderCategories() {
        when(faqs.findAllByOrderByCategorySortOrderAscCategoryIdAscSortOrderAscIdAsc()).thenReturn(List.of());
        assertThat(service.list()).isEmpty();
    }

    @Test
    void groupsByCategoryIdAndPreservesStoredOrderAndMultilineText() {
        var first = category(7L, "운영진이 바꾼 구분", 0);
        var second = category(2L, "다른 구분", 1);
        var firstQuestion = Faq.create(first, "질문 1", "첫 줄\n둘째 줄", 0);
        var nextQuestion = Faq.create(first, "질문 2", "답변 2", 1);
        var otherQuestion = Faq.create(second, "질문 3", "답변 3", 0);
        when(faqs.findAllByOrderByCategorySortOrderAscCategoryIdAscSortOrderAscIdAsc())
                .thenReturn(List.of(firstQuestion, nextQuestion, otherQuestion));

        var result = service.list().stream().map(PublicFaqCategoryResponse::from).toList();

        assertThat(result).extracting(PublicFaqCategoryResponse::id).containsExactly(7L, 2L);
        assertThat(result.get(0).name()).isEqualTo("운영진이 바꾼 구분");
        assertThat(result.get(0).faqs()).extracting(PublicFaqCategoryResponse.Item::question)
                .containsExactly("질문 1", "질문 2");
        assertThat(result.get(0).faqs().get(0).answer()).isEqualTo("첫 줄\n둘째 줄");
        assertThat(result.get(1).faqs()).hasSize(1);
    }

    private FaqCategory category(long id, String name, int order) {
        var category = FaqCategory.create(name, order);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}
