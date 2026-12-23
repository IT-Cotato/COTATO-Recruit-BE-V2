package com.cotato.recruit.domain.member.service;

import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import org.springframework.data.domain.PageRequest;

final class MemberPageRequest {

    private MemberPageRequest() {}

    static PageRequest of(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST, "페이지는 0부터, 크기는 1~100까지 지정하세요.");
        }
        return PageRequest.of(page, size);
    }
}
