package com.cotato.recruit.domain.content.repository;

import com.cotato.recruit.domain.content.entity.FaqCategory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FaqCategoryRepository extends JpaRepository<FaqCategory, Long> {

    List<FaqCategory> findAllByOrderBySortOrderAscIdAsc();

    boolean existsByName(String name);

    boolean existsByNameAndIdNot(String name, Long id);
}
