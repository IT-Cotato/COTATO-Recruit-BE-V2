package com.cotato.recruit.domain.member.repository;

import com.cotato.recruit.domain.member.entity.MemberRoleHistory;
import org.springframework.data.repository.Repository;

public interface MemberRoleHistoryRepository extends Repository<MemberRoleHistory, Long> {

    <S extends MemberRoleHistory> S save(S history);

    boolean existsByChangeType(MemberRoleHistory.ChangeType changeType);
}
