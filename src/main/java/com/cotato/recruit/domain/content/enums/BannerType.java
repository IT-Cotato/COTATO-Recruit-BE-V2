package com.cotato.recruit.domain.content.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 배너가 걸리는 위치. */
@Getter
@RequiredArgsConstructor
public enum BannerType {
    LOGIN("로그인 화면 좌측"),
    MYPAGE("지원현황 상단"),
    HOME("홈 메인");

    private final String description;
}
