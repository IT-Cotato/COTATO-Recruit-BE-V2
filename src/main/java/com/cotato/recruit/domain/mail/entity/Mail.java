package com.cotato.recruit.domain.mail.entity;

import com.cotato.recruit.domain.mail.enums.MailStatus;
import com.cotato.recruit.global.common.entity.BaseEntity;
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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 메일 발송 한 건(바로 발송, 예약). 보낸 시점의 내용을 그대로 보관한다.
 * 받는 그룹은 실제 발송 시점에 명단으로 풀어 MailRecipient 를 만든다.
 */
@Getter
@Entity
@Table(name = "mails")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Mail extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 사용한 템플릿 ID
    @Column(name = "template_id")
    private Long templateId;

    // 템플릿 이름 복사본. 템플릿을 지워도 내역에 보인다
    @Column(name = "template_name", length = 100)
    private String templateName;

    // 발신자 이름
    @Column(name = "sender_name", nullable = false, length = 50)
    private String senderName;

    @Column(name = "from_address", length = 320)
    private String fromAddress;

    // 메일 제목
    @Column(nullable = false, length = 80)
    private String subject;

    // 메일 본문
    @Column(nullable = false, columnDefinition = "mediumtext")
    private String body;

    // 즉시 발송 대기 / 예약 / 발송 중 / 발송 / 예약 취소
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private MailStatus status;

    // 예약 일시
    @Column(name = "scheduled_at")
    private LocalDateTime scheduledAt;

    // 실제 발송 일시
    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    // 발송한 운영진의 회원 ID
    @Column(name = "sender_id", nullable = false)
    private Long senderId;

    // 받는 그룹의 기수
    @Column
    private Integer generation;

    // 고른 받는 그룹 (JSON)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recipient_groups", columnDefinition = "json")
    private String recipientGroups;

    // 직접 입력한 이메일 (JSON)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "direct_emails", columnDefinition = "json")
    private String directEmails;

    // 그룹에서 뺀 이메일 (JSON)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "excluded_emails", columnDefinition = "json")
    private String excludedEmails;

    @Column(name = "idempotency_key", length = 128)
    private String idempotencyKey;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    // 예약 수정과 발송이 겹치는 것을 막는 값
    @Version
    @Column(nullable = false)
    private Long version;
}
