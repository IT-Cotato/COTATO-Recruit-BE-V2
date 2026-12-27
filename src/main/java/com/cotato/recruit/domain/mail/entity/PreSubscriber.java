package com.cotato.recruit.domain.mail.entity;

import com.cotato.recruit.global.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 모집 사전 알림 신청자. 신청 일시는 createdAt 이다.
 */
@Getter
@Entity
@Table(name = "pre_subscribers")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PreSubscriber extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 신청한 이메일 (중복 불가)
    @Column(nullable = false, unique = true, length = 320)
    private String email;

    // 수신 거부 시각
    @Column(name = "unsubscribed_at")
    private LocalDateTime unsubscribedAt;
}
