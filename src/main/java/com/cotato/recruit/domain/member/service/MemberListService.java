package com.cotato.recruit.domain.member.service;

import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.entity.MemberStatus;
import com.cotato.recruit.domain.member.repository.MemberListRepository;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberListService {

    private final MemberListRepository members;

    public enum RoleFilter {
        ALL(Set.of(MemberRole.values())),
        ADMIN(MemberRole.OPERATORS),
        MEMBER(Set.of(MemberRole.MEMBER));

        private final Set<MemberRole> roles;

        RoleFilter(Set<MemberRole> roles) {
            this.roles = roles;
        }
    }

    public record Summary(long totalCount, long adminCount, long memberCount) {}
    public record Result(Page<MemberListRepository.Row> page, Summary summary) {}

    // 검색 결과, 페이지 수, 전체 권한 집계를 같은 MySQL 스냅샷에서 읽는다.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Result list(Member actor, RoleFilter role, String keyword, int page, int size) {
        if (actor.getStatus() != MemberStatus.ACTIVE) {
            throw new RecruitException(ErrorCode.AUTH_ACCOUNT_BLOCKED);
        }
        if (!MemberRole.OPERATORS.contains(actor.getRole())) {
            throw new RecruitException(ErrorCode.AUTH_ACCESS_DENIED);
        }
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST, "페이지는 0부터, 크기는 1~100까지 지정하세요.");
        }

        String term = keyword.strip();
        if (term.codePointCount(0, term.length()) > 320) {
            throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST, "검색어는 320자 이내로 입력하세요.");
        }
        String pattern = term.isEmpty() ? null : "%" + term.replace("!", "!!")
                .replace("%", "!%").replace("_", "!_") + "%";
        var result = members.search(role.roles, pattern, PageRequest.of(page, size));
        return new Result(result, summary());
    }

    private Summary summary() {
        long admins = 0;
        long ordinary = 0;
        for (var count : members.countByRole()) {
            if (MemberRole.OPERATORS.contains(count.getRole())) {
                admins += count.getTotal();
            } else {
                ordinary += count.getTotal();
            }
        }
        return new Summary(admins + ordinary, admins, ordinary);
    }
}
