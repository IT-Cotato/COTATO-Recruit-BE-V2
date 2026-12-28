package com.cotato.recruit.domain.content.service;

import com.cotato.recruit.domain.content.entity.Faq;
import com.cotato.recruit.domain.content.repository.FaqRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FaqQueryService {

    private final FaqRepository faqs;

    public record CategoryView(Long id, String name, int sortOrder, List<Faq> faqs) {}

    /** FAQ가 있는 구분만 반환한다. 저장된 구분·FAQ 순서와 답변의 줄바꿈을 유지한다. */
    @Transactional(readOnly = true)
    public List<CategoryView> list() {
        var grouped = new LinkedHashMap<Long, CategoryView>();
        for (var faq : faqs.findAllByOrderByCategorySortOrderAscCategoryIdAscSortOrderAscIdAsc()) {
            var category = faq.getCategory();
            var view = grouped.computeIfAbsent(category.getId(), id ->
                    new CategoryView(id, category.getName(), category.getSortOrder(), new ArrayList<>()));
            view.faqs().add(faq);
        }
        return grouped.values().stream()
                .map(c -> new CategoryView(c.id(), c.name(), c.sortOrder(), List.copyOf(c.faqs())))
                .toList();
    }
}
