package com.cotato.recruit.domain.recruitment.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 공고의 게시 설정. 임시저장은 운영진만 보고, 공개는 지원자에게 보인다. */
@Getter
@RequiredArgsConstructor
public enum PublishStatus {
    DRAFT("임시저장"),
    PUBLISHED("공개");

    private final String description;
}
