package com.cotato.recruit.domain.recruitment.service;

import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.recruitment.entity.Recruitment;
import com.cotato.recruit.domain.recruitment.entity.RecruitmentDetails;
import com.cotato.recruit.domain.recruitment.enums.PublishStatus;
import com.cotato.recruit.domain.recruitment.repository.RecruitmentRepository;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영진의 모집 공고 관리. 권한을 확인하고 저장·변경한다.
 * 입력값 검증과 상태 변경 규칙은 엔터티 쪽에 두고, HTTP 요청·응답은 다루지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RecruitmentService {

    private final RecruitmentRepository recruitments;
    private final Clock clock;

    /**
     * 공고를 등록하거나 임시저장한다.
     * 공개하면 필수값과 일정을 검사하고, 임시저장은 검사하지 않는다.
     */
    @Transactional
    public Recruitment create(Member actor, RecruitmentDetails details, PublishStatus publishStatus) {
        actor.requireOperator();
        return recruitments.save(Recruitment.create(details, publishStatus, actor.getId(), LocalDateTime.now(clock)));
    }

    /**
     * 공고를 수정한다. 화면의 전체 값으로 덮어쓴다.
     * version 은 화면이 불러온 값이며, 그사이 다른 변경이 있었으면 덮어쓰지 않는다.
     */
    @Transactional
    public void update(Member actor, long recruitmentId, long version, RecruitmentDetails details,
            PublishStatus publishStatus) {
        actor.requireOperator();
        var recruitment = lock(recruitmentId);
        if (recruitment.getVersion() != version) {
            throw new RecruitException(ErrorCode.RECRUITMENT_CONFLICT);
        }
        recruitment.update(details, publishStatus, actor.getId(), LocalDateTime.now(clock));
    }

    /**
     * 모집 중인 공고를 접수 마감 전에 바로 닫는다.
     */
    @Transactional
    public void closeEarly(Member actor, long recruitmentId) {
        actor.requireOperator();
        lock(recruitmentId).closeEarly(actor.getId(), LocalDateTime.now(clock));
    }

    /**
     * 조기 마감을 취소하고 다시 모집한다. 접수 마감 전이어야 한다.
     */
    @Transactional
    public void reopen(Member actor, long recruitmentId) {
        actor.requireOperator();
        lock(recruitmentId).reopen(actor.getId(), LocalDateTime.now(clock));
    }

    /**
     * 공고를 삭제한다. 지원서가 참조하므로 행은 남기고 삭제 시각만 기록한다.
     */
    @Transactional
    public void delete(Member actor, long recruitmentId) {
        actor.requireOperator();
        lock(recruitmentId).delete(actor.getId(), LocalDateTime.now(clock));
    }

    private Recruitment lock(long recruitmentId) {
        return recruitments.findForUpdate(recruitmentId)
                .orElseThrow(() -> new RecruitException(ErrorCode.RECRUITMENT_NOT_FOUND));
    }
}
