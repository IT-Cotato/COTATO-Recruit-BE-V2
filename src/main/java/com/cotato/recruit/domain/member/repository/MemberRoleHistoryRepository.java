package com.cotato.recruit.domain.member.repository;

import com.cotato.recruit.domain.member.entity.MemberRole;
import com.cotato.recruit.domain.member.entity.MemberRoleHistory;
import com.cotato.recruit.domain.member.entity.MemberRoleHistory.ActorType;
import com.cotato.recruit.domain.member.entity.MemberRoleHistory.ChangeType;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface MemberRoleHistoryRepository extends Repository<MemberRoleHistory, Long> {

    <S extends MemberRoleHistory> S save(S history);

    boolean existsByChangeType(ChangeType changeType);

    interface Row {
        Long getId();
        Long getTargetMemberId();
        String getTargetDisplayName();
        ActorType getActorType();
        Long getActorMemberId();
        String getActorDisplayName();
        MemberRole getPreviousRole();
        MemberRole getNewRole();
        ChangeType getChangeType();
        long getRoleVersion();
        LocalDateTime getCreatedAt();
    }

    // 최초 지정은 실행 회원이 없는 SYSTEM 이력이다. 이름만 현재 회원에서 읽고 권한은 이력 값을 사용한다.
    @Query("""
            select h.id as id, h.targetMemberId as targetMemberId, t.displayName as targetDisplayName,
                   h.actorType as actorType, h.actorMemberId as actorMemberId, a.displayName as actorDisplayName,
                   h.previousRole as previousRole, h.newRole as newRole, h.changeType as changeType,
                   h.roleVersion as roleVersion, h.createdAt as createdAt
            from MemberRoleHistory h
            join Member t on t.id = h.targetMemberId
            left join Member a on a.id = h.actorMemberId
            where (:targetMemberId is null or h.targetMemberId = :targetMemberId)
              and (:actorMemberId is null or h.actorMemberId = :actorMemberId)
              and (:changeType is null or h.changeType = :changeType)
            order by h.createdAt desc, h.id desc
            """)
    Page<Row> search(@Param("targetMemberId") Long targetMemberId, @Param("actorMemberId") Long actorMemberId,
            @Param("changeType") ChangeType changeType, Pageable pageable);
}
