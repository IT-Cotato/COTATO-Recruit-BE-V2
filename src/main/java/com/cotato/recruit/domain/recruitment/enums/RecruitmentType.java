package com.cotato.recruit.domain.recruitment.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 공고의 모집 구분. 추가 모집은 같은 기수·파트를 한 번 더 모집할 때 쓴다. */
@Getter
@RequiredArgsConstructor
public enum RecruitmentType {
    REGULAR("정규 모집"),
    ADDITIONAL("추가 모집");

    private final String description;
}
