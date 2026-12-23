package com.cotato.recruit.domain.member.service;

import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.entity.MemberRoleHistory.ChangeType;
import com.cotato.recruit.domain.member.repository.MemberRoleHistoryRepository;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberRoleHistoryService {

    private final MemberRoleHistoryRepository histories;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<MemberRoleHistoryRepository.Row> list(Member viewer, Long targetMemberId, Long actorMemberId,
            ChangeType changeType, int page, int size) {
        viewer.requireOperator();
        if ((targetMemberId != null && targetMemberId <= 0) || (actorMemberId != null && actorMemberId <= 0)) {
            throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST, "회원 ID는 양수여야 합니다.");
        }
        return histories.search(targetMemberId, actorMemberId, changeType, MemberPageRequest.of(page, size));
    }
}
