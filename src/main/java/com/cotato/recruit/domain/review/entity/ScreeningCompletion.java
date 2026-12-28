package com.cotato.recruit.domain.review.entity;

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
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 공고의 단계별 '심사 완료' 기록. 행이 있으면 그 단계의 결과는 바꿀 수 없다.
 */
@Getter
@Entity
@Table(name = "screening_completions", uniqueConstraints = {
        @UniqueConstraint(name = "uk_screening_completions_recruitment_stage", columnNames = {"recruitment_id", "stage"})
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ScreeningCompletion extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 어느 공고인지
    @Column(name = "recruitment_id", nullable = false, updatable = false)
    private Long recruitmentId;

    // 1차 서류 / 2차 면접
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ScreeningStage stage;

    // 심사를 완료한 시각
    @Column(name = "completed_at", nullable = false)
    private LocalDateTime completedAt;

    // 완료한 운영진의 회원 ID
    @Column(name = "completed_by", nullable = false)
    private Long completedBy;
}
