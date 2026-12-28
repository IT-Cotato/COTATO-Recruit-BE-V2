package com.cotato.recruit.domain.review.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 운영진 개인 평가. 참고용이며 합격 결과를 바꾸지 않는다. */
@Getter
@RequiredArgsConstructor
public enum EvaluationDecision {
    UNREVIEWED("확인 전"),
    PASS("합격"),
    FAIL("불합격"),
    HOLD("보류");

    private final String description;
}
