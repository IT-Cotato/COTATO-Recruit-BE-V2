package com.cotato.recruit.domain.member.repository;

import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.entity.MemberRole;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByGoogleSub(String googleSub);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.id = :id")
    Optional<Member> findByIdForUpdate(@Param("id") long id);

    boolean existsByRole(MemberRole role);

    /**
     * Google sub의 UNIQUE 제약으로 동시 최초 가입을 직렬화한다.
     * 기존 회원의 role/status는 갱신하지 않으며, 네이티브 갱신도 version을 증가시킨다.
     */
    @Modifying
    @Query(value = """
            INSERT INTO members (google_sub, email, display_name, last_login_at, created_at, updated_at)
            VALUES (:googleSub, :email, :displayName, :now, :now, :now) AS incoming
            ON DUPLICATE KEY UPDATE
                email = incoming.email,
                display_name = incoming.display_name,
                last_login_at = incoming.last_login_at,
                updated_at = incoming.updated_at,
                version = members.version + 1
            """, nativeQuery = true)
    void upsertGoogleMember(@Param("googleSub") String googleSub, @Param("email") String email,
            @Param("displayName") String displayName, @Param("now") LocalDateTime now);
}
