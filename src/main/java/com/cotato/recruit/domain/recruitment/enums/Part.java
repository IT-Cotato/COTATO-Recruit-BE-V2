package com.cotato.recruit.domain.recruitment.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 모집 파트. 공고, 지원서 양식, 지원서가 함께 쓴다. FAQ 구분은 운영진이 편집하므로 이 값을 쓰지 않는다. */
@Getter
@RequiredArgsConstructor
public enum Part {
    PRODUCT_MANAGER("기획"),
    DESIGN("디자인"),
    FRONTEND("프론트엔드"),
    BACKEND("백엔드");

    private final String description;
}
