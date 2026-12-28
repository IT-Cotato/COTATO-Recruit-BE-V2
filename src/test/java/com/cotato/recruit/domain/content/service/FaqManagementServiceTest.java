package com.cotato.recruit.domain.content.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cotato.recruit.domain.content.entity.Faq;
import com.cotato.recruit.domain.content.entity.FaqCategory;
import com.cotato.recruit.domain.content.repository.FaqCategoryRepository;
import com.cotato.recruit.domain.content.repository.FaqRepository;
import com.cotato.recruit.domain.content.service.FaqManagementService.CategoryInput;
import com.cotato.recruit.domain.content.service.FaqManagementService.FaqInput;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class FaqManagementServiceTest {

    private final FaqCategoryRepository categories = mock(FaqCategoryRepository.class);
    private final FaqRepository faqs = mock(FaqRepository.class);
    private final Member actor = mock(Member.class);
    private final FaqManagementService service = new FaqManagementService(categories, faqs);
    private FaqCategory category;

    @BeforeEach
    void setUp() {
        category = category(1L, "공통 질문");
    }

    @Test
    void deniedActorCannotReadOrWriteContent() {
        doThrow(new RecruitException(ErrorCode.AUTH_ACCESS_DENIED)).when(actor).requireOperator();
        assertError(() -> service.listCategories(actor), ErrorCode.AUTH_ACCESS_DENIED);
        assertError(() -> service.listFaqs(actor, 1L), ErrorCode.AUTH_ACCESS_DENIED);
        assertError(() -> service.saveCategories(actor, List.of()), ErrorCode.AUTH_ACCESS_DENIED);
        assertError(() -> service.saveFaqs(actor, 1L, List.of()), ErrorCode.AUTH_ACCESS_DENIED);
        verifyNoInteractions(categories, faqs);
    }

    @Test
    void distinguishesEmptyCategoryFromMissingCategory() {
        when(categories.findById(1L)).thenReturn(Optional.of(category));
        when(faqs.findAllByCategoryIdOrderBySortOrderAscIdAsc(1L)).thenReturn(List.of());
        assertThat(service.listFaqs(actor, 1L)).isEmpty();
        assertError(() -> service.listFaqs(actor, 2L), ErrorCode.FAQ_CATEGORY_NOT_FOUND);
        assertError(() -> service.listFaqs(actor, 0L), ErrorCode.COMMON_BAD_REQUEST);
    }

    @Test
    void categorySummaryIncludesZeroCountCategories() {
        var other = category(2L, "Design");
        var count = mock(FaqRepository.CategoryCount.class);
        when(count.getCategoryId()).thenReturn(1L);
        when(count.getFaqCount()).thenReturn(3L);
        when(categories.findAllByOrderBySortOrderAscIdAsc()).thenReturn(List.of(category, other));
        when(faqs.countByCategory()).thenReturn(List.of(count));
        assertThat(service.listCategories(actor)).extracting(FaqManagementService.CategoryView::faqCount)
                .containsExactly(3L, 0L);
    }

    @Test
    void savesMixedFaqEditsAndDeletesOnlyOmittedRowsInCurrentCategory() {
        var removed = faq(10L);
        var retained = faq(11L);
        when(categories.findByIdForUpdate(1L)).thenReturn(Optional.of(category));
        when(faqs.findAllByCategoryIdOrderBySortOrderAscIdAsc(1L)).thenReturn(List.of(removed, retained));
        when(faqs.saveAllAndFlush(anyList())).thenAnswer(call -> call.getArgument(0));

        var result = service.saveFaqs(actor, 1L, List.of(
                new FaqInput(11L, "수정 질문", "첫 줄\n둘째 줄"), new FaqInput(null, "새 질문", "답변")));

        verify(faqs).deleteAll(List.of(removed));
        assertThat(result).extracting(Faq::getSortOrder).containsExactly(0, 1);
        assertThat(result.get(0)).isSameAs(retained);
        assertThat(result.get(0).getAnswer()).isEqualTo("첫 줄\n둘째 줄");
        assertThat(result.get(1).getCategory()).isSameAs(category);
    }

    @Test
    void rejectsForeignOrDuplicateFaqIdsBeforeChangingAnything() {
        var existing = faq(10L);
        when(categories.findByIdForUpdate(1L)).thenReturn(Optional.of(category));
        when(faqs.findAllByCategoryIdOrderBySortOrderAscIdAsc(1L)).thenReturn(List.of(existing));
        assertError(() -> service.saveFaqs(actor, 1L, List.of(new FaqInput(99L, "질문", "답변"))),
                ErrorCode.FAQ_INVALID_REFERENCE);
        assertError(() -> service.saveFaqs(actor, 1L, List.of(
                new FaqInput(10L, "첫째", "답변"), new FaqInput(10L, "둘째", "답변"))),
                ErrorCode.FAQ_INVALID_REFERENCE);
        assertThat(existing.getQuestion()).isEqualTo("기존 질문");
    }

    @Test
    void rejectsUnknownCategoryIdsAndDuplicateNamesBeforeDeleting() {
        when(categories.findAllForUpdate()).thenReturn(List.of(category));
        assertError(() -> service.saveCategories(actor, List.of(new CategoryInput(99L, "이름"))),
                ErrorCode.FAQ_INVALID_REFERENCE);
        assertError(() -> service.saveCategories(actor, List.of(
                new CategoryInput(null, "Design"), new CategoryInput(null, "Design"))),
                ErrorCode.FAQ_CATEGORY_NAME_CONFLICT);
        assertError(() -> service.saveCategories(actor, List.of(
                new CategoryInput(1L, "이름1"), new CategoryInput(1L, "이름2"))),
                ErrorCode.FAQ_INVALID_REFERENCE);
        verifyNoInteractions(faqs);
        assertThat(category.getName()).isEqualTo("공통 질문");
    }

    @Test
    void emptySnapshotsDeleteAllRowsInTheirScope() {
        var existing = faq(10L);
        when(categories.findByIdForUpdate(1L)).thenReturn(Optional.of(category));
        when(faqs.findAllByCategoryIdOrderBySortOrderAscIdAsc(1L)).thenReturn(List.of(existing));
        when(faqs.saveAllAndFlush(anyList())).thenAnswer(call -> call.getArgument(0));
        assertThat(service.saveFaqs(actor, 1L, List.of())).isEmpty();
        verify(faqs).deleteAll(List.of(existing));

        when(categories.findAllForUpdate()).thenReturn(List.of(category));
        when(faqs.countByCategory()).thenReturn(List.of());
        assertThat(service.saveCategories(actor, List.of())).isEmpty();
        verify(categories).deleteAll(List.of(category));
    }

    private FaqCategory category(long id, String name) {
        var result = FaqCategory.create(name, 0);
        ReflectionTestUtils.setField(result, "id", id);
        return result;
    }

    private Faq faq(long id) {
        var result = Faq.create(category, "기존 질문", "기존 답변", 0);
        ReflectionTestUtils.setField(result, "id", id);
        return result;
    }

    private void assertError(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(RecruitException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
