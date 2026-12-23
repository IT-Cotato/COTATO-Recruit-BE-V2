package com.cotato.recruit.domain.member.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Immutable
@Table(name = "member_role_histories")
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberRoleHistory {

    public enum ActorType { SYSTEM, MEMBER }
    public enum ChangeType { INITIAL_MASTER, GRANT_ADMIN, REVOKE_ADMIN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "target_member_id", nullable = false)
    private Long targetMemberId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "actor_type", nullable = false, length = 20)
    private ActorType actorType;

    @Column(name = "actor_member_id")
    private Long actorMemberId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "previous_role", nullable = false, length = 20)
    private MemberRole previousRole;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "new_role", nullable = false, length = 20)
    private MemberRole newRole;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "change_type", nullable = false, length = 30)
    private ChangeType changeType;

    @Column(name = "role_version", nullable = false)
    private long roleVersion;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    static MemberRoleHistory roleChanged(long actorId, long memberId, MemberRole previousRole,
            MemberRole newRole, long roleVersion) {
        var history = new MemberRoleHistory();
        history.targetMemberId = memberId;
        history.actorType = ActorType.MEMBER;
        history.actorMemberId = actorId;
        history.previousRole = previousRole;
        history.newRole = newRole;
        history.changeType = newRole == MemberRole.ADMIN ? ChangeType.GRANT_ADMIN : ChangeType.REVOKE_ADMIN;
        history.roleVersion = roleVersion;
        return history;
    }

    static MemberRoleHistory initialMaster(long memberId, long roleVersion) {
        var history = new MemberRoleHistory();
        history.targetMemberId = memberId;
        history.actorType = ActorType.SYSTEM;
        history.previousRole = MemberRole.MEMBER;
        history.newRole = MemberRole.MASTER;
        history.changeType = ChangeType.INITIAL_MASTER;
        history.roleVersion = roleVersion;
        return history;
    }
}
