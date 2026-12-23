package com.cotato.recruit.domain.member.repository;

import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.entity.MemberRole;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface MemberListRepository extends Repository<Member, Long> {

    interface Row {
        Long getId();
        String getDisplayName();
        String getEmail();
        LocalDateTime getCreatedAt();
        MemberRole getRole();
        long getRoleVersion();
    }

    interface RoleCount {
        MemberRole getRole();
        long getTotal();
    }

    @Query("select m.role as role, count(m) as total from Member m group by m.role")
    List<RoleCount> countByRole();

    // MySQL의 이름·이메일 컬럼은 대소문자를 구분하지 않는다. 동시 가입은 PK로 순서를 고정한다.
    @Query("""
            select m.id as id, m.displayName as displayName, m.email as email,
                   m.createdAt as createdAt, m.role as role, m.roleVersion as roleVersion
            from Member m
            where m.role in :roles
              and (:pattern is null or m.displayName like :pattern escape '!' or m.email like :pattern escape '!')
            order by m.createdAt desc, m.id desc
            """)
    Page<Row> search(@Param("roles") Set<MemberRole> roles, @Param("pattern") String pattern, Pageable pageable);
}
