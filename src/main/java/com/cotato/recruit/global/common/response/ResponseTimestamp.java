package com.cotato.recruit.global.common.response;

import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.experimental.UtilityClass;

/** 공통 응답의 timestamp만 한국 시간으로 표시한다. 회원의 사건 시각은 UTC를 유지한다. */
@UtilityClass
class ResponseTimestamp {

    static final String PATTERN = "yyyy-MM-dd HH:mm:ss";
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    static LocalDateTime now() {
        return LocalDateTime.now(SEOUL);
    }
}
