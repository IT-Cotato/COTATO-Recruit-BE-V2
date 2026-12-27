package com.cotato.recruit.domain.content.entity;

import com.cotato.recruit.global.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * FAQ 한 항목. 구분은 바꿀 수 없고, 구분을 지우면 함께 지운다.
 */
@Getter
@Entity
@Table(name = "faqs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Faq extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 속한 구분
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false, updatable = false)
    private FaqCategory category;

    // 질문
    @Column(nullable = false, length = 80)
    private String question;

    // 답변 (줄바꿈만 지원)
    @Column(nullable = false, length = 1000)
    private String answer;

    // 구분 안의 표시 순서
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
