package com.cotato.recruit.domain.content.service;

import com.cotato.recruit.domain.content.entity.Faq;
import com.cotato.recruit.domain.content.entity.FaqCategory;
import com.cotato.recruit.domain.content.repository.FaqCategoryRepository;
import com.cotato.recruit.domain.content.repository.FaqRepository;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FaqManagementService {

    private final FaqCategoryRepository categories;
    private final FaqRepository faqs;

    public record CategoryInput(Long id, String name) {}
    public record FaqInput(Long id, String question, String answer) {}
    public record CategoryView(Long id, String name, int sortOrder, long faqCount) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<CategoryView> listCategories(Member actor) {
        actor.requireOperator();
        return categoryViews(categories.findAllByOrderBySortOrderAscIdAsc());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Faq> listFaqs(Member actor, long categoryId) {
        actor.requireOperator();
        requirePositiveCategoryId(categoryId);
        categories.findById(categoryId)
                .orElseThrow(() -> new RecruitException(ErrorCode.FAQ_CATEGORY_NOT_FOUND));
        return faqs.findAllByCategoryIdOrderBySortOrderAscIdAsc(categoryId);
    }

    /** 전체 구분 목록을 교체한다. 삭제, 이름 교환, 추가를 한 트랜잭션으로 반영한다. */
    @Transactional
    public List<CategoryView> saveCategories(Member actor, List<CategoryInput> inputs) {
        actor.requireOperator();
        var current = categories.findAllForUpdate();
        var byId = current.stream().collect(Collectors.toMap(FaqCategory::getId, Function.identity()));
        Set<Long> retained = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (var input : inputs) {
            if (input.id() != null && (!byId.containsKey(input.id()) || !retained.add(input.id()))) {
                throw new RecruitException(ErrorCode.FAQ_INVALID_REFERENCE);
            }
            if (!names.add(input.name())) {
                throw new RecruitException(ErrorCode.FAQ_CATEGORY_NAME_CONFLICT);
            }
        }

        try {
            categories.deleteAll(current.stream().filter(c -> !retained.contains(c.getId())).toList());
            categories.flush();
            // 이름 UNIQUE 제약 때문에 A↔B 이름 교환도 중간 상태 없이 저장되도록 이름을 잠시 비운다.
            // 임시 이름은 트랜잭션 밖에 노출되지 않으며 실패하면 삭제까지 모두 롤백된다.
            for (var input : inputs) {
                if (input.id() != null) {
                    var category = byId.get(input.id());
                    if (!category.getName().equals(input.name())) {
                        category.update(UUID.randomUUID().toString().replace("-", "").substring(0, 30),
                                category.getSortOrder());
                    }
                }
            }
            categories.flush();

            List<FaqCategory> saved = new ArrayList<>();
            for (int order = 0; order < inputs.size(); order++) {
                var input = inputs.get(order);
                var category = input.id() == null
                        ? FaqCategory.create(input.name(), order) : byId.get(input.id());
                category.update(input.name(), order);
                saved.add(category);
            }
            categories.saveAllAndFlush(saved);
            return categoryViews(saved);
        } catch (DataIntegrityViolationException e) {
            // 대소문자·악센트 등 MySQL 정렬 규칙에 따른 중복도 DB의 UNIQUE 제약으로 검사한다.
            throw new RecruitException(ErrorCode.FAQ_CATEGORY_NAME_CONFLICT, e);
        }
    }

    /** 요청에서 생략한 FAQ는 삭제한다. 다른 구분의 FAQ를 가져오거나 구분을 변경할 수 없다. */
    @Transactional
    public List<Faq> saveFaqs(Member actor, long categoryId, List<FaqInput> inputs) {
        actor.requireOperator();
        requirePositiveCategoryId(categoryId);
        // 같은 구분의 FAQ 저장과 구분 삭제를 직렬화한다.
        var category = categories.findByIdForUpdate(categoryId)
                .orElseThrow(() -> new RecruitException(ErrorCode.FAQ_CATEGORY_NOT_FOUND));
        var current = faqs.findAllByCategoryIdOrderBySortOrderAscIdAsc(categoryId);
        Map<Long, Faq> byId = current.stream().collect(Collectors.toMap(Faq::getId, Function.identity()));
        Set<Long> retained = new HashSet<>();
        for (var input : inputs) {
            if (input.id() != null && (!byId.containsKey(input.id()) || !retained.add(input.id()))) {
                throw new RecruitException(ErrorCode.FAQ_INVALID_REFERENCE);
            }
        }

        faqs.deleteAll(current.stream().filter(f -> !retained.contains(f.getId())).toList());
        List<Faq> saved = new ArrayList<>();
        for (int order = 0; order < inputs.size(); order++) {
            var input = inputs.get(order);
            var faq = input.id() == null
                    ? Faq.create(category, input.question(), input.answer(), order) : byId.get(input.id());
            faq.update(input.question(), input.answer(), order);
            saved.add(faq);
        }
        return faqs.saveAllAndFlush(saved);
    }

    private List<CategoryView> categoryViews(List<FaqCategory> ordered) {
        var counts = faqs.countByCategory().stream()
                .collect(Collectors.toMap(FaqRepository.CategoryCount::getCategoryId,
                        FaqRepository.CategoryCount::getFaqCount));
        return ordered.stream().map(c -> new CategoryView(c.getId(), c.getName(), c.getSortOrder(),
                counts.getOrDefault(c.getId(), 0L))).toList();
    }

    private void requirePositiveCategoryId(long categoryId) {
        if (categoryId < 1) {
            throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST, "구분 ID는 1 이상이어야 합니다.");
        }
    }
}
