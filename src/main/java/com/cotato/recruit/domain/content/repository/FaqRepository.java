package com.cotato.recruit.domain.content.repository;

import com.cotato.recruit.domain.content.entity.Faq;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface FaqRepository extends JpaRepository<Faq, Long> {

    List<Faq> findAllByCategoryIdOrderBySortOrderAscIdAsc(Long categoryId);

    /** 공개 목록에서 사용하는 구분도 함께 조회한다. FAQ가 없는 구분은 포함되지 않는다. */
    @EntityGraph(attributePaths = "category")
    List<Faq> findAllByOrderByCategorySortOrderAscCategoryIdAscSortOrderAscIdAsc();

    @Query("""
            select f.category.id as categoryId, count(f) as faqCount
            from Faq f
            group by f.category.id
            """)
    List<CategoryCount> countByCategory();

    interface CategoryCount {
        Long getCategoryId();

        long getFaqCount();
    }
}
