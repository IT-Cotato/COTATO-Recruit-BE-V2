package com.cotato.recruit.domain.content.entity;

import com.cotato.recruit.domain.content.enums.BannerType;
import com.cotato.recruit.global.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 위치별 배너 이미지. 위치마다 한 행이며, 행이 없으면 프론트의 기본 이미지를 쓴다.
 */
@Getter
@Entity
@Table(name = "banners")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Banner extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // LOGIN: 로그인 좌측, MYPAGE: 지원현황 상단, HOME: 홈 메인
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, unique = true, length = 20)
    private BannerType type;

    // 배너 이미지 파일 ID
    @Column(name = "file_id", nullable = false)
    private Long fileId;
}
