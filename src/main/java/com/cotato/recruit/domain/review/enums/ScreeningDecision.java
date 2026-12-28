package com.cotato.recruit.domain.review.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 단계별 공식 합격 여부. 예비합격은 2차 면접에만 쓴다. */
@Getter
@RequiredArgsConstructor
public enum ScreeningDecision {
    UNREVIEWED("확인 전"),
    PASS("합격"),
    FAIL("불합격"),
    WAITLIST("예비합격"),
    HOLD("보류");

    private final String description;
}
