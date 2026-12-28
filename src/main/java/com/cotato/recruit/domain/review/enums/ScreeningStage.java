package com.cotato.recruit.domain.review.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 심사 단계. */
@Getter
@RequiredArgsConstructor
public enum ScreeningStage {
    DOCUMENT("1차 서류"),
    INTERVIEW("2차 면접");

    private final String description;
}
