package com.cotato.recruit.domain.content.entity;

import com.cotato.recruit.global.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 모든 공고 상세 하단에 공통으로 보이는 문의 링크. 최대 5개 제한은 서비스가 검사한다.
 */
@Getter
@Entity
@Table(name = "contact_links")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ContactLink extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 채널명 (예: 카카오톡 채널)
    @Column(name = "channel_name", nullable = false, length = 30)
    private String channelName;

    // 화면에 보이는 글자 (예: cotato)
    @Column(name = "display_text", nullable = false, length = 50)
    private String displayText;

    // 링크. 메일 주소는 mailto: 로 저장
    @Column(nullable = false, length = 500)
    private String url;

    // 표시 순서
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
