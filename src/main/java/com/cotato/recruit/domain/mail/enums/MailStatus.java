package com.cotato.recruit.domain.mail.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 메일 발송 한 건의 진행 상태. */
@Getter
@RequiredArgsConstructor
public enum MailStatus {
    QUEUED("즉시 발송 대기"),
    SCHEDULED("예약"),
    SENDING("발송 중"),
    SENT("발송 완료"),
    CANCELED("예약 취소");

    private final String description;
}
