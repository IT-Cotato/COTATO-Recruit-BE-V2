package com.cotato.recruit.fixture;

import static com.cotato.recruit.fixture.RecruitmentDetailsFixture.NOW;

import com.cotato.recruit.domain.recruitment.entity.Recruitment;
import com.cotato.recruit.domain.recruitment.enums.PublishStatus;

/** 공고 엔터티 테스트 데이터. 고정한 날짜를 쓰며 저장은 하지 않는다. */
public final class RecruitmentFixture {

    private RecruitmentFixture() {
    }

    public static Recruitment published() {
        return Recruitment.create(RecruitmentDetailsFixture.publishable(), PublishStatus.PUBLISHED, 1L, NOW);
    }

    public static Recruitment draft() {
        return Recruitment.create(RecruitmentDetailsFixture.empty(), PublishStatus.DRAFT, 1L, NOW);
    }
}
