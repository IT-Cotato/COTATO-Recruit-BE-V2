package com.cotato.recruit.domain.mail.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 메일을 받는 그룹. 직접 입력한 주소는 그룹이 없다. */
@Getter
@RequiredArgsConstructor
public enum RecipientGroup {
    PRE_SUBSCRIBER("사전 알림 신청자"),
    APPLICANT("지원자"),
    DOCUMENT_PASS("서류 합격자"),
    FINAL_PASS("최종 합격자");

    private final String description;
}
