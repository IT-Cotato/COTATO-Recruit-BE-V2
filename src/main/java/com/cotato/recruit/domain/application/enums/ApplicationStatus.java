package com.cotato.recruit.domain.application.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 지원서의 작성 상태. */
@Getter
@RequiredArgsConstructor
public enum ApplicationStatus {
    DRAFT("임시저장"),
    SUBMITTED("제출 완료");

    private final String description;
}
