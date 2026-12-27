package com.cotato.recruit.domain.form.entity;

import com.cotato.recruit.domain.recruitment.entity.Part;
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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 파트별 지원서 양식의 한 버전. 5단계 전체를 통째로 담는다.
 * 저장할 때마다 새 행을 만들고 기존 행은 고치지 않는다. 작성 중인 지원서가 예전 버전을 계속 참조한다.
 */
@Getter
@Entity
@Table(name = "application_forms", uniqueConstraints = {
        @UniqueConstraint(name = "uk_application_forms_part_version", columnNames = {"part", "version_no"})
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ApplicationForm extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 어느 파트의 양식인지
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private Part part;

    // 파트 안의 양식 버전. 1부터 증가
    @Column(name = "version_no", nullable = false)
    private int versionNo;

    // 개인정보 약관 버전. 약관이 바뀐 저장에서만 증가
    @Column(name = "terms_version", nullable = false)
    private int termsVersion;

    // 5단계의 항목과 문항 전체 (JSON)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "content", columnDefinition = "json", nullable = false)
    private String content;

    // 저장한 운영진의 회원 ID
    @Column(name = "saved_by", nullable = false)
    private Long savedBy;
}
