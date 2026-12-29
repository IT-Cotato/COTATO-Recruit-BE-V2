package com.cotato.recruit.domain.recruitment.entity;

import com.cotato.recruit.domain.recruitment.enums.Part;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentType;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * 운영진이 공고에 적는 입력값 묶음과 공개할 수 있는지의 검사. 일시는 UTC, 면접 날짜는 한국 날짜다.
 * 임시저장은 비어 있는 값을 허용하므로 검사는 공개할 때만 호출한다. 길이 제한은 요청 DTO 가 맡는다.
 */
public record RecruitmentDetails(
        Integer generation,
        Part part,
        RecruitmentType recruitmentType,
        String title,
        String regularSession,
        String activityPeriod,
        String content,
        LocalDateTime applicationStartAt,
        LocalDateTime applicationEndAt,
        LocalDateTime documentResultAt,
        LocalDate interviewStartDate,
        LocalDate interviewEndDate,
        LocalDateTime finalResultAt
) {

    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MM.dd");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("MM.dd HH:mm");

    public RecruitmentDetails {
        recruitmentType = recruitmentType == null ? RecruitmentType.REGULAR : recruitmentType;
        title = blankToNull(title);
        regularSession = blankToNull(regularSession);
        activityPeriod = blankToNull(activityPeriod);
        // 본문은 편집기가 만든 HTML 이라 앞뒤를 다듬지 않는다.
        content = content == null || content.isBlank() ? null : content;
        // DB(DATETIME(6))에 저장되는 값 그대로 순서를 비교해야 하므로 마이크로초 아래를 버린다.
        applicationStartAt = toStoredPrecision(applicationStartAt);
        applicationEndAt = toStoredPrecision(applicationEndAt);
        documentResultAt = toStoredPrecision(documentResultAt);
        finalResultAt = toStoredPrecision(finalResultAt);
    }

    /** 필수값과 일정 순서를 확인한다. 처음으로 어긋난 항목 하나를 알려 준다. */
    public void requirePublishable(LocalDateTime now) {
        requirePublishable(now, true);
    }

    /** 접수가 끝난 공고도 발표일은 고칠 수 있어야 하므로, 마감이 현재 이후인지는 필요할 때만 확인한다. */
    void requirePublishable(LocalDateTime now, boolean checkDeadline) {
        require(generation, "기수를 입력해 주세요.");
        require(part, "지원 파트를 선택해 주세요.");
        require(title, "공고 제목을 입력해 주세요.");
        require(regularSession, "정기 세션을 입력해 주세요.");
        require(activityPeriod, "활동 기간을 입력해 주세요.");
        require(content, "모집 상세를 입력해 주세요.");
        require(applicationStartAt, "서류 접수 시작 일시를 입력해 주세요.");
        require(applicationEndAt, "서류 접수 마감 일시를 입력해 주세요.");
        require(documentResultAt, "서류 합격 발표 일시를 입력해 주세요.");
        require(interviewStartDate, "면접 시작일을 입력해 주세요.");
        require(interviewEndDate, "면접 종료일을 입력해 주세요.");
        require(finalResultAt, "최종 합격 발표 일시를 입력해 주세요.");

        requireOrder(applicationStartAt.isBefore(applicationEndAt),
                "서류 접수 마감은 서류 접수 시작(%s) 이후로 설정해 주세요.".formatted(format(applicationStartAt)));
        requireOrder(!checkDeadline || applicationEndAt.isAfter(now), "서류 접수 마감은 현재 시각 이후로 설정해 주세요.");
        requireOrder(applicationEndAt.isBefore(documentResultAt),
                "서류 합격 발표는 서류 접수 마감(%s) 이후로 설정해 주세요.".formatted(format(applicationEndAt)));
        // 면접은 날짜만 받으므로 발표 일시는 한국 날짜로 바꿔 비교한다. 같은 날은 허용하지 않는다.
        LocalDate documentResultDate = koreanTime(documentResultAt).toLocalDate();
        requireOrder(documentResultDate.isBefore(interviewStartDate),
                "면접은 서류 합격 발표(%s) 이후로 설정해 주세요.".formatted(DATE.format(documentResultDate)));
        requireOrder(!interviewEndDate.isBefore(interviewStartDate),
                "면접 종료일은 면접 시작일(%s)과 같거나 이후로 설정해 주세요.".formatted(DATE.format(interviewStartDate)));
        requireOrder(interviewEndDate.isBefore(koreanTime(finalResultAt).toLocalDate()),
                "최종 합격 발표는 면접 종료(%s) 이후로 설정해 주세요.".formatted(DATE.format(interviewEndDate)));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static LocalDateTime toStoredPrecision(LocalDateTime value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
    }

    private static void require(Object value, String message) {
        if (value == null) {
            throw new RecruitException(ErrorCode.RECRUITMENT_REQUIRED_VALUE, message);
        }
    }

    private static void requireOrder(boolean valid, String message) {
        if (!valid) {
            throw new RecruitException(ErrorCode.RECRUITMENT_INVALID_SCHEDULE, message);
        }
    }

    static LocalDateTime koreanTime(LocalDateTime utc) {
        return utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(KOREA).toLocalDateTime();
    }

    private static String format(LocalDateTime utc) {
        return DATE_TIME.format(koreanTime(utc));
    }
}
