package com.cotato.recruit.domain.recruitment.entity;

import com.cotato.recruit.global.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 공고의 추가 일정(사전 과제, 코딩 테스트 등). 필수 4단계는 Recruitment 컬럼에 있고 여기에 넣지 않는다.
 */
@Getter
@Entity
@Table(name = "recruitment_schedules")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecruitmentSchedule extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 어느 공고의 일정인지
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recruitment_id", nullable = false)
    private Recruitment recruitment;

    // 일정 이름 (예: 사전 과제)
    @Column(nullable = false, length = 50)
    private String name;

    // 시작 일시
    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    // 종료 일시 (없을 수 있음)
    @Column(name = "end_at")
    private LocalDateTime endAt;

    // 표시 순서
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
