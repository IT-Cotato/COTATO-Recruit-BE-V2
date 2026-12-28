package com.cotato.recruit.domain.recruitment.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 조회 시점에 일정과 조기 마감 여부로 계산하는 모집 상태. DB 에 저장하지 않는다. */
@Getter
@RequiredArgsConstructor
public enum RecruitmentStatus {
    DRAFT("임시저장"),
    SCHEDULED("모집 예정"),
    OPEN("모집 중"),
    CLOSED("모집 마감");

    private final String description;
}
