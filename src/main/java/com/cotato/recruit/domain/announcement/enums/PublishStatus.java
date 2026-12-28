package com.cotato.recruit.domain.announcement.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 발표 문구의 게시 상태. */
@Getter
@RequiredArgsConstructor
public enum PublishStatus {
    DRAFT("임시저장"),
    PUBLISHED("게시");

    private final String description;
}
