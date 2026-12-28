package com.cotato.recruit.domain.announcement.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 발표 문구를 보여 줄 대상의 결과 구분. */
@Getter
@RequiredArgsConstructor
public enum ResultType {
    DOCUMENT_PASS("서류 합격"),
    DOCUMENT_FAIL("서류 불합격"),
    FINAL_PASS("최종 합격"),
    FINAL_WAITLIST("최종 예비합격"),
    FINAL_FAIL("최종 불합격");

    private final String description;
}
