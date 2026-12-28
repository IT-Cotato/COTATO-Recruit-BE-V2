package com.cotato.recruit.domain.recruitment.service;

import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.recruitment.entity.Recruitment;
import com.cotato.recruit.domain.recruitment.entity.RecruitmentDetails;
import com.cotato.recruit.domain.recruitment.enums.PublishStatus;
import com.cotato.recruit.domain.recruitment.repository.RecruitmentRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영진의 모집 공고 관리. 권한을 확인하고 저장한다.
 * 입력값 검증 규칙은 엔터티 쪽에 두고, HTTP 요청·응답은 다루지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RecruitmentService {

    private final RecruitmentRepository recruitments;
    private final Clock clock;

    @Transactional
    public Recruitment create(Member actor, RecruitmentDetails details, PublishStatus publishStatus) {
        actor.requireOperator();
        return recruitments.save(Recruitment.create(details, publishStatus, actor.getId(), LocalDateTime.now(clock)));
    }
}
