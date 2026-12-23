package com.cotato.recruit.domain.member.service;

import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.repository.MemberRepository;
import com.cotato.recruit.domain.member.repository.MemberRoleHistoryRepository;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberRoleChangeService {

    private final MemberRepository members;
    private final MemberRoleHistoryRepository histories;

    public record Result(long memberId, MemberRole previousRole, MemberRole role, long roleVersion) {}

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result change(long actorId, long targetId, MemberRole next, long expectedRoleVersion) {
        if (targetId <= 0) {
            throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST);
        }

        // 서로를 동시에 강등하는 경우에도 같은 순서로 잠근다. 대기 중 바뀐 요청자 권한도 다시 검사한다.
        var first = members.findByIdForUpdate(Math.min(actorId, targetId));
        var second = actorId == targetId ? first : members.findByIdForUpdate(Math.max(actorId, targetId));
        var actor = (actorId <= targetId ? first : second)
                .orElseThrow(() -> new RecruitException(ErrorCode.AUTH_LOGIN_REQUIRED));
        actor.requireOperator();
        var target = (actorId <= targetId ? second : first)
                .orElseThrow(() -> new RecruitException(ErrorCode.MEMBER_NOT_FOUND));

        var previous = target.getRole();
        target.changeRole(actorId, next, expectedRoleVersion).ifPresent(history -> {
            // 회원 UPDATE와 이력 INSERT가 함께 커밋되거나 함께 롤백된다.
            members.flush();
            histories.save(history);
        });
        return new Result(target.getId(), previous, target.getRole(), target.getRoleVersion());
    }
}
