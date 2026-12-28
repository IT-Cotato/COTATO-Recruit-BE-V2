package com.cotato.recruit.domain.application.entity;

import com.cotato.recruit.domain.application.enums.ApplicationStatus;
import com.cotato.recruit.domain.recruitment.enums.Part;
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
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 지원자 한 명이 공고 하나에 쓴 지원서. 작성을 시작한 양식 버전(formId)에 묶인다.
 * 운영진의 평가와 심사 결과는 담지 않는다.
 */
@Getter
@Entity
@Table(name = "applications", uniqueConstraints = {
        @UniqueConstraint(name = "uk_applications_member_recruitment", columnNames = {"member_id", "recruitment_id"})
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Application extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 지원한 공고 ID
    @Column(name = "recruitment_id", nullable = false, updatable = false)
    private Long recruitmentId;

    // 지원한 회원 ID
    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;

    // 작성을 시작한 때의 양식 버전 ID
    @Column(name = "form_id", nullable = false, updatable = false)
    private Long formId;

    // 기수 (공고에서 복사)
    @Column(nullable = false, updatable = false)
    private int generation;

    // 지원 파트 (공고에서 복사)
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private Part part;

    // DRAFT: 임시 저장, SUBMITTED: 제출
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ApplicationStatus status;

    // 작성한 답변 전체 (JSON)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "answers", columnDefinition = "json")
    private String answers;

    // 이름. 목록·검색용으로 따로 저장
    @Column(name = "applicant_name", length = 50)
    private String applicantName;

    // 학교. 목록·검색용으로 따로 저장
    @Column(length = 50)
    private String school;

    // 개인정보 동의 시각
    @Column(name = "privacy_agreed_at")
    private LocalDateTime privacyAgreedAt;

    // 제출 시각
    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    // 동시 저장 감지용
    @Version
    @Column(nullable = false)
    private Long version;
}
