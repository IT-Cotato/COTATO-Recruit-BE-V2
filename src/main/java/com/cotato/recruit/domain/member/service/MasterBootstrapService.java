package com.cotato.recruit.domain.member.service;

import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.entity.MemberRoleHistory.ChangeType;
import com.cotato.recruit.domain.member.entity.MemberStatus;
import com.cotato.recruit.domain.member.repository.MemberRepository;
import com.cotato.recruit.domain.member.repository.MemberRoleHistoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 최초 설정 명령의 컨텍스트에서만 등록한다. */
@RequiredArgsConstructor
public class MasterBootstrapService {

    public enum Result { INITIALIZED, ALREADY_INITIALIZED }

    private final MemberRepository members;
    private final MemberRoleHistoryRepository histories;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result initialize(long memberId, String googleSub) {
        if (memberId <= 0 || googleSub == null || googleSub.isBlank() || googleSub.length() > 255) {
            throw new IllegalArgumentException("회원 식별 정보를 확인하세요.");
        }
        var target = members.findByIdForUpdate(memberId)
                .orElseThrow(() -> new IllegalStateException("대상 회원이 없습니다."));
        if (!target.getGoogleSub().equals(googleSub) || target.getStatus() != MemberStatus.ACTIVE) {
            throw new IllegalStateException("대상 회원의 식별 정보 또는 상태를 확인하세요.");
        }
        if (target.getRole() == MemberRole.MASTER) {
            return Result.ALREADY_INITIALIZED;
        }
        if (members.existsByRole(MemberRole.MASTER) || histories.existsByChangeType(ChangeType.INITIAL_MASTER)) {
            throw new IllegalStateException("이미 최초 마스터가 지정되었습니다.");
        }

        var history = target.initializeMaster();
        // 대상이 다른 동시 실행은 MySQL의 master_slot 유일 제약으로 직렬화한다.
        members.flush();
        histories.save(history);
        return Result.INITIALIZED;
    }
}
