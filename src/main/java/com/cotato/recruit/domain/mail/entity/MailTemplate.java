package com.cotato.recruit.domain.mail.entity;

import com.cotato.recruit.global.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 메일 템플릿. 이미 보냈거나 예약한 메일은 내용을 복사해 가므로 템플릿을 고쳐도 영향이 없다.
 */
@Getter
@Entity
@Table(name = "mail_templates")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MailTemplate extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 템플릿 이름
    @Column(nullable = false, length = 100)
    private String name;

    // 발신자 이름
    @Column(name = "sender_name", nullable = false, length = 50)
    private String senderName;

    // 메일 제목
    @Column(nullable = false, length = 80)
    private String subject;

    // 메일 본문
    @Column(nullable = false, columnDefinition = "mediumtext")
    private String body;

    // 마지막으로 수정한 운영진의 회원 ID. 기본 템플릿은 비운다
    @Column(name = "updated_by")
    private Long updatedBy;

    @Version
    @Column(nullable = false)
    private Long version;
}
