package com.cotato.recruit.domain.mail.entity;

import com.cotato.recruit.domain.mail.enums.RecipientGroup;
import com.cotato.recruit.domain.mail.enums.SendResult;
import com.cotato.recruit.global.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 메일 한 건의 받는 사람 한 명과 발송 결과. recipientGroup 이 비어 있으면 직접 입력이다.
 */
@Getter
@Entity
@Table(name = "mail_recipients", uniqueConstraints = {
        @UniqueConstraint(name = "uk_mail_recipients_mail_email", columnNames = {"mail_id", "email"})
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MailRecipient extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 어느 메일인지
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mail_id", nullable = false)
    private Mail mail;

    // 받는 주소
    @Column(nullable = false, length = 320)
    private String email;

    // 속한 그룹. 비우면 직접 입력
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "recipient_group", length = 30)
    private RecipientGroup recipientGroup;

    // 대기 / 성공 / 실패
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private SendResult result;

    // 실패 사유
    @Column(name = "failure_reason", length = 500)
    private String failureReason;
}
