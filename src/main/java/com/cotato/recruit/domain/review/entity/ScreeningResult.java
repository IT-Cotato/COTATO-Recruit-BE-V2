package com.cotato.recruit.domain.review.entity;

import com.cotato.recruit.domain.review.enums.ScreeningDecision;
import com.cotato.recruit.domain.review.enums.ScreeningStage;
import com.cotato.recruit.global.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 지원서의 단계별 공식 합격 여부. 운영진 전체가 함께 확정한다.
 * 예비 순위의 파트 내 중복 검사와 심사 완료 후 수정 금지는 서비스가 맡는다.
 */
@Getter
@Entity
@Table(name = "screening_results", uniqueConstraints = {
        @UniqueConstraint(name = "uk_screening_results_application_stage", columnNames = {"application_id", "stage"})
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ScreeningResult extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 대상 지원서 ID
    @Column(name = "application_id", nullable = false, updatable = false)
    private Long applicationId;

    // 1차 서류 / 2차 면접
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ScreeningStage stage;

    // 확인 전 / 합격 / 불합격 / 예비합격(2차만) / 보류
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ScreeningDecision decision;

    // 예비 순위. 예비합격일 때만
    @Column(name = "waitlist_rank")
    private Integer waitlistRank;

    // 마지막으로 정한 운영진의 회원 ID
    @Column(name = "decided_by")
    private Long decidedBy;

    // 여러 운영진의 동시 수정 감지용
    @Version
    @Column(nullable = false)
    private Long version;
}
