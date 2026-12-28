package com.cotato.recruit.domain.mail.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 받는 사람 한 명의 발송 결과. */
@Getter
@RequiredArgsConstructor
public enum SendResult {
    PENDING("발송 대기"),
    SUCCESS("발송 성공"),
    FAILED("발송 실패");

    private final String description;
}
