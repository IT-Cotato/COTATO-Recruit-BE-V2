package com.cotato.recruit.domain.content.entity;

import com.cotato.recruit.global.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * FAQ 구분. 운영진이 이름과 순서를 편집하므로 모집 파트(Part)와 별개다.
 */
@Getter
@Entity
@Table(name = "faq_categories")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FaqCategory extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 구분 이름 (중복 불가)
    @Column(nullable = false, unique = true, length = 30)
    private String name;

    // 표시 순서
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    public static FaqCategory create(String name, int sortOrder) {
        var category = new FaqCategory();
        category.update(name, sortOrder);
        return category;
    }

    public void update(String name, int sortOrder) {
        this.name = name;
        this.sortOrder = sortOrder;
    }
}
