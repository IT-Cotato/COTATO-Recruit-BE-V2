package com.cotato.recruit.domain.announcement.entity;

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
 * 공고의 결과별 발표 문구. 발표 일시는 갖지 않고 Recruitment 의 일정을 따른다.
 * 행이 없으면 '작성 전'이다.
 */
@Getter
@Entity
@Table(name = "announcements", uniqueConstraints = {
        @UniqueConstraint(name = "uk_announcements_recruitment_result", columnNames = {"recruitment_id", "result_type"})
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Announcement extends BaseEntity {

    public enum ResultType { DOCUMENT_PASS, DOCUMENT_FAIL, FINAL_PASS, FINAL_WAITLIST, FINAL_FAIL }
    public enum PublishStatus { DRAFT, PUBLISHED }

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 어느 공고의 문구인지
    @Column(name = "recruitment_id", nullable = false, updatable = false)
    private Long recruitmentId;

    // 서류 합격·불합격, 최종 합격·예비합격·불합격
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "result_type", nullable = false, length = 30)
    private ResultType resultType;

    // 상단 이미지 파일 ID. 비우면 기본 이미지
    @Column(name = "image_file_id")
    private Long imageFileId;

    // 본문. {{이름}} 변수를 쓸 수 있다
    @Column(columnDefinition = "mediumtext")
    private String body;

    // 버튼 문구
    @Column(name = "button_text", length = 30)
    private String buttonText;

    // 버튼 링크
    @Column(name = "button_url", length = 500)
    private String buttonUrl;

    // DRAFT: 임시저장, PUBLISHED: 게시됨
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "publish_status", nullable = false, length = 20)
    private PublishStatus publishStatus;

    // 게시한 시각
    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    // 마지막으로 수정한 운영진의 회원 ID
    @Column(name = "updated_by", nullable = false)
    private Long updatedBy;
}
