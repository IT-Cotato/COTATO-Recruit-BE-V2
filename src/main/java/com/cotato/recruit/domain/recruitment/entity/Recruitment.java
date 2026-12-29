package com.cotato.recruit.domain.recruitment.entity;

import com.cotato.recruit.domain.recruitment.enums.Part;
import com.cotato.recruit.domain.recruitment.enums.PublishStatus;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentStatus;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentType;
import com.cotato.recruit.global.common.entity.BaseEntity;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 모집 공고 한 건. 공고에 적는 내용, 필수 모집 일정, 게시 상태를 가진다.
 * 모집 예정·중·마감은 저장하지 않고 일정과 closedEarlyAt 으로 계산한다. 임시저장을 위해 입력값은 비어 있을 수 있다.
 */
@Getter
@Entity
@Table(name = "recruitments")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Recruitment extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 기수 (예: 15)
    @Column
    private Integer generation;

    // 모집 파트
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 30)
    private Part part;

    // 정규 모집 / 추가 모집
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "recruitment_type", nullable = false, length = 20)
    private RecruitmentType recruitmentType;

    // 공고 제목
    @Column(length = 50)
    private String title;

    // 정기 세션 (예: 매주 금요일 19시)
    @Column(name = "regular_session", length = 100)
    private String regularSession;

    // 활동 기간 (예: 2027년 01월 ~ 2027년 06월)
    @Column(name = "activity_period", length = 100)
    private String activityPeriod;

    // 모집 상세. 편집기로 쓴 본문 전체
    @Column(columnDefinition = "mediumtext")
    private String content;

    // 서류 접수 시작
    @Column(name = "application_start_at")
    private LocalDateTime applicationStartAt;

    // 서류 접수 마감
    @Column(name = "application_end_at")
    private LocalDateTime applicationEndAt;

    // 서류 합격 발표
    @Column(name = "document_result_at")
    private LocalDateTime documentResultAt;

    // 면접 시작일 (날짜만)
    @Column(name = "interview_start_date")
    private LocalDate interviewStartDate;

    // 면접 종료일 (날짜만)
    @Column(name = "interview_end_date")
    private LocalDate interviewEndDate;

    // 최종 합격 발표
    @Column(name = "final_result_at")
    private LocalDateTime finalResultAt;

    // DRAFT: 비공개(임시저장), PUBLISHED: 공개
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "publish_status", nullable = false, length = 20)
    private PublishStatus publishStatus;

    // 조기 마감한 시각. 다시 모집하면 비운다
    @Column(name = "closed_early_at")
    private LocalDateTime closedEarlyAt;

    // 삭제 시각. 지원서를 남겨야 해서 행은 지우지 않는다
    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    // 등록한 운영진의 회원 ID
    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    // 마지막으로 수정한 운영진의 회원 ID
    @Column(name = "updated_by", nullable = false)
    private Long updatedBy;

    // 두 운영진의 동시 수정 감지용
    @Version
    @Column(nullable = false)
    private Long version;

    /** 새 공고를 만든다. 공개 상태로 만들 때는 필수값과 일정 순서를 먼저 확인한다. */
    public static Recruitment create(RecruitmentDetails details, PublishStatus publishStatus, long memberId,
            LocalDateTime now) {
        if (publishStatus == PublishStatus.PUBLISHED) {
            details.requirePublishable(now);
        }
        var recruitment = new Recruitment();
        recruitment.apply(details);
        recruitment.publishStatus = publishStatus;
        recruitment.createdBy = memberId;
        recruitment.updatedBy = memberId;
        return recruitment;
    }

    /**
     * 저장한 공고를 고친다. 지원서가 기수·파트를 복사해 가므로 공개한 공고는 기수·파트·모집 구분을 바꿀 수 없고,
     * 임시저장으로 되돌릴 수도 없다. 이미 공개한 공고는 접수 마감을 바꿀 때만 마감을 현재 시각과 비교한다.
     */
    public void update(RecruitmentDetails details, PublishStatus newStatus, long memberId, LocalDateTime now) {
        boolean published = publishStatus == PublishStatus.PUBLISHED;
        if (published) {
            requireAllowed(newStatus == PublishStatus.PUBLISHED, "공개한 공고는 비공개로 바꿀 수 없습니다.");
            requireAllowed(Objects.equals(generation, details.generation()) && part == details.part()
                    && recruitmentType == details.recruitmentType(), "공개한 공고는 기수, 지원 파트, 모집 구분을 바꿀 수 없습니다.");
        }
        if (newStatus == PublishStatus.PUBLISHED) {
            details.requirePublishable(now,
                    !published || !applicationEndAt.equals(details.applicationEndAt()));
        }
        apply(details);
        publishStatus = newStatus;
        updatedBy = memberId;
    }

    /** 접수 마감 전에 모집을 바로 닫는다. 모집 중인 공고만 가능하다. */
    public void closeEarly(long memberId, LocalDateTime now) {
        requireAllowed(statusAt(now) == RecruitmentStatus.OPEN, "모집 중인 공고만 마감할 수 있습니다.");
        closedEarlyAt = now;
        updatedBy = memberId;
    }

    /** 조기 마감을 취소한다. 접수 마감이 지났으면 공고 수정에서 마감 일시를 먼저 바꿔야 한다. */
    public void reopen(long memberId, LocalDateTime now) {
        requireAllowed(isClosedEarly(), "조기 마감한 공고만 다시 모집할 수 있습니다.");
        requireAllowed(now.isBefore(applicationEndAt), "서류 접수 마감이 지났습니다. 공고 수정에서 마감 일시를 바꿔 주세요.");
        closedEarlyAt = null;
        updatedBy = memberId;
    }

    /** 삭제 시각만 남긴다. 제출된 지원서가 이 공고를 참조하므로 행은 지우지 않는다. */
    public void delete(long memberId, LocalDateTime now) {
        deletedAt = now;
        updatedBy = memberId;
    }

    /** 접수 시작 시각부터 모집 중이고, 마감 시각이 되면 마감이다. */
    public RecruitmentStatus statusAt(LocalDateTime now) {
        if (publishStatus == PublishStatus.DRAFT) {
            return RecruitmentStatus.DRAFT;
        }
        if (isClosedEarly()) {
            return RecruitmentStatus.CLOSED;
        }
        // 공개 공고는 등록할 때 필수값을 확인했으므로 접수 시작·마감이 있다.
        if (now.isBefore(applicationStartAt)) {
            return RecruitmentStatus.SCHEDULED;
        }
        return now.isBefore(applicationEndAt) ? RecruitmentStatus.OPEN : RecruitmentStatus.CLOSED;
    }

    /** 모집 중일 때만 접수 마감까지 남은 날 수(D-N)를 한국 날짜 기준으로 알려 준다. */
    public Optional<Long> daysLeftAt(LocalDateTime now) {
        if (statusAt(now) != RecruitmentStatus.OPEN) {
            return Optional.empty();
        }
        return Optional.of(ChronoUnit.DAYS.between(RecruitmentDetails.koreanTime(now).toLocalDate(),
                RecruitmentDetails.koreanTime(applicationEndAt).toLocalDate()));
    }

    public boolean isClosedEarly() {
        return closedEarlyAt != null;
    }

    private static void requireAllowed(boolean allowed, String message) {
        if (!allowed) {
            throw new RecruitException(ErrorCode.RECRUITMENT_NOT_ALLOWED, message);
        }
    }

    private void apply(RecruitmentDetails details) {
        generation = details.generation();
        part = details.part();
        recruitmentType = details.recruitmentType();
        title = details.title();
        regularSession = details.regularSession();
        activityPeriod = details.activityPeriod();
        content = details.content();
        applicationStartAt = details.applicationStartAt();
        applicationEndAt = details.applicationEndAt();
        documentResultAt = details.documentResultAt();
        interviewStartDate = details.interviewStartDate();
        interviewEndDate = details.interviewEndDate();
        finalResultAt = details.finalResultAt();
    }
}
