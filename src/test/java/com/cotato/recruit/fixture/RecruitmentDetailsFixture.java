package com.cotato.recruit.fixture;

import com.cotato.recruit.domain.recruitment.entity.RecruitmentDetails;
import com.cotato.recruit.domain.recruitment.enums.Part;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentType;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 공고 입력값 테스트 데이터. 고정한 날짜를 쓰며 검증은 하지 않는다. */
public final class RecruitmentDetailsFixture {

    // 모두 UTC. 서류 발표 01-20 09:00 UTC 는 한국 01-20 18:00 이다.
    public static final LocalDateTime NOW = LocalDateTime.of(2027, 1, 1, 0, 0);
    public static final LocalDateTime START = LocalDateTime.of(2027, 1, 2, 0, 0);
    public static final LocalDateTime END = LocalDateTime.of(2027, 1, 16, 0, 0);
    public static final LocalDateTime DOCUMENT = LocalDateTime.of(2027, 1, 20, 9, 0);
    public static final LocalDate INTERVIEW_START = LocalDate.of(2027, 1, 23);
    public static final LocalDate INTERVIEW_END = LocalDate.of(2027, 1, 24);
    public static final LocalDateTime FINAL = LocalDateTime.of(2027, 1, 28, 9, 0);

    private RecruitmentDetailsFixture() {
    }

    public static RecruitmentDetails publishable() {
        return schedule(START, END, DOCUMENT, INTERVIEW_START, INTERVIEW_END, FINAL);
    }

    public static RecruitmentDetails schedule(LocalDateTime start, LocalDateTime end, LocalDateTime document,
            LocalDate interviewStart, LocalDate interviewEnd, LocalDateTime result) {
        return new RecruitmentDetails(15, Part.BACKEND, null, "제목", "매주 금요일", "6개월", "본문",
                start, end, document, interviewStart, interviewEnd, result);
    }

    public static RecruitmentDetails values(Integer generation, Part part, String title, String content,
            LocalDateTime start, LocalDateTime result) {
        return new RecruitmentDetails(generation, part, null, title, "매주 금요일", "6개월", content,
                start, END, DOCUMENT, INTERVIEW_START, INTERVIEW_END, result);
    }

    public static RecruitmentDetails of(RecruitmentType type) {
        return new RecruitmentDetails(15, Part.BACKEND, type, "제목", "매주 금요일", "6개월", "본문",
                START, END, DOCUMENT, INTERVIEW_START, INTERVIEW_END, FINAL);
    }

    public static RecruitmentDetails empty() {
        return new RecruitmentDetails(null, null, null, "  ", null, null, null, null, null, null, null, null, null);
    }
}
