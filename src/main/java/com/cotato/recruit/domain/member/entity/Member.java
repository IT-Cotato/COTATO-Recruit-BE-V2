package com.cotato.recruit.domain.member.entity;

import com.cotato.recruit.global.common.entity.BaseEntity;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "members")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "google_sub", nullable = false, unique = true, length = 255)
    private String googleSub;

    @Column(nullable = false, length = 320)
    private String email;

    @Column(name = "display_name", length = 255)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private MemberRole role;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private MemberStatus status;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "role_version", nullable = false)
    private long roleVersion;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    public void requireOperator() {
        if (status != MemberStatus.ACTIVE) {
            throw new RecruitException(ErrorCode.AUTH_ACCOUNT_BLOCKED);
        }
        if (!MemberRole.OPERATORS.contains(role)) {
            throw new RecruitException(ErrorCode.AUTH_ACCESS_DENIED);
        }
    }

    public Optional<MemberRoleHistory> changeRole(long actorId, MemberRole next, long expectedRoleVersion) {
        if (id == actorId) {
            throw new RecruitException(ErrorCode.MEMBER_SELF_ROLE_CHANGE);
        }
        if (role == MemberRole.MASTER) {
            throw new RecruitException(ErrorCode.MEMBER_MASTER_PROTECTED);
        }
        if ((next != MemberRole.ADMIN && next != MemberRole.MEMBER) || expectedRoleVersion < 0) {
            throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST);
        }
        if (roleVersion != expectedRoleVersion) {
            throw new RecruitException(ErrorCode.MEMBER_ROLE_CONFLICT);
        }
        if (role == next) {
            return Optional.empty();
        }
        if (next == MemberRole.ADMIN && status != MemberStatus.ACTIVE) {
            throw new RecruitException(ErrorCode.MEMBER_BLOCKED_GRANT);
        }
        var previous = role;
        role = next;
        roleVersion++;
        return Optional.of(MemberRoleHistory.roleChanged(actorId, id, previous, role, roleVersion));
    }

    public MemberRoleHistory initializeMaster() {
        if (role != MemberRole.MEMBER || status != MemberStatus.ACTIVE) {
            throw new IllegalStateException("활성 일반 회원만 최초 마스터로 지정할 수 있습니다.");
        }
        role = MemberRole.MASTER;
        roleVersion++;
        return MemberRoleHistory.initialMaster(id, roleVersion);
    }
}
