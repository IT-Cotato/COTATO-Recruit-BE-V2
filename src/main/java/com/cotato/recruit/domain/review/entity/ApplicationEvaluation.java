package com.cotato.recruit.domain.review.entity;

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
 * 운영진 한 명이 지원서 하나에 남긴 개인 평가와 메모. 참고용이며 합격 결과(ScreeningResult)를 바꾸지 않는다.
 */
@Getter
@Entity
@Table(name = "application_evaluations", uniqueConstraints = {
        @UniqueConstraint(name = "uk_evaluations_application_evaluator", columnNames = {"application_id", "evaluator_id"})
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ApplicationEvaluation extends BaseEntity {

    public enum EvaluationDecision { UNREVIEWED, PASS, FAIL, HOLD }

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 평가한 지원서 ID
    @Column(name = "application_id", nullable = false, updatable = false)
    private Long applicationId;

    // 평가한 운영진의 회원 ID
    @Column(name = "evaluator_id", nullable = false, updatable = false)
    private Long evaluatorId;

    // 확인 전 / 합격 / 불합격 / 보류
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private EvaluationDecision decision;

    // 메모. 다른 운영진도 읽을 수 있다
    @Column(length = 300)
    private String memo;

    // 메모를 저장한 시각
    @Column(name = "memo_saved_at")
    private LocalDateTime memoSavedAt;
}
