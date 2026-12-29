package com.cotato.recruit.domain.recruitment.service;

import com.cotato.recruit.domain.application.enums.ApplicationStatus;
import com.cotato.recruit.domain.member.entity.Member;
import com.cotato.recruit.domain.member.repository.MemberRepository;
import com.cotato.recruit.domain.recruitment.entity.Recruitment;
import com.cotato.recruit.domain.recruitment.enums.Part;
import com.cotato.recruit.domain.recruitment.enums.RecruitmentStatus;
import com.cotato.recruit.domain.recruitment.repository.ApplicantCountRepository;
import com.cotato.recruit.domain.recruitment.repository.RecruitmentRepository;
import com.cotato.recruit.global.exception.ErrorCode;
import com.cotato.recruit.global.exception.RecruitException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영진의 모집 공고 목록·상세 조회. 상태, 지원자 수, 등록자 이름을 붙여 돌려준다.
 * 저장이나 변경은 하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RecruitmentQueryService {

    // 파트 순, 같은 파트는 등록 순. 파트를 아직 고르지 않은 임시저장은 뒤에 둔다.
    private static final Comparator<Recruitment> LIST_ORDER = Comparator
            .comparing(Recruitment::getPart, Comparator.nullsLast(Comparator.<Part>naturalOrder()))
            .thenComparing(Recruitment::getId);

    private final RecruitmentRepository recruitments;
    private final ApplicantCountRepository applicantCounts;
    private final MemberRepository members;
    private final Clock clock;

    /** 목록 조건. 값이 없는 조건은 거르지 않는다. */
    public record Condition(Part part, RecruitmentStatus status, Integer generation, String keyword) {}

    public record Summary(long totalCount, long scheduledCount, long openCount, long closedCount, long draftCount) {}

    /** 공고에 조회 시점의 값을 붙인 결과. daysLeft 는 모집 중이 아니면 없다. */
    public record View(Recruitment recruitment, RecruitmentStatus status, Long daysLeft, long applicantCount,
            String createdByName, String updatedByName) {}

    public record ListResult(Summary summary, List<View> views) {}

    /**
     * 상태별 건수와 조건에 맞는 공고 목록을 조회한다.
     * 건수, 목록, 지원자 수는 같은 MySQL 스냅샷에서 읽는다.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ListResult list(Member actor, Condition condition) {
        actor.requireOperator();
        var now = LocalDateTime.now(clock);
        // 상태를 일정으로 계산하고 건수는 전체 기준이라 모두 읽은 뒤 거른다. 공고는 기수마다 몇 건이다.
        var all = recruitments.findAllByDeletedAtIsNull();
        String keyword = condition.keyword().strip().toLowerCase(Locale.ROOT);
        var matched = all.stream()
                .filter(r -> condition.part() == null || r.getPart() == condition.part())
                .filter(r -> condition.status() == null || r.statusAt(now) == condition.status())
                .filter(r -> condition.generation() == null || condition.generation().equals(r.getGeneration()))
                .filter(r -> keyword.isEmpty() || containsKeyword(r, keyword))
                .sorted(LIST_ORDER)
                .toList();
        return new ListResult(summarize(all, now), views(matched, now));
    }

    /**
     * 공고 하나를 상세 조회한다. 없거나 삭제한 공고는 404 다.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public View detail(Member actor, long recruitmentId) {
        actor.requireOperator();
        var recruitment = recruitments.findByIdAndDeletedAtIsNull(recruitmentId)
                .orElseThrow(() -> new RecruitException(ErrorCode.RECRUITMENT_NOT_FOUND));
        return views(List.of(recruitment), LocalDateTime.now(clock)).get(0);
    }

    private static boolean containsKeyword(Recruitment recruitment, String keyword) {
        return recruitment.getTitle() != null && recruitment.getTitle().toLowerCase(Locale.ROOT).contains(keyword);
    }

    private static Summary summarize(List<Recruitment> all, LocalDateTime now) {
        var counts = all.stream().collect(Collectors.groupingBy(r -> r.statusAt(now), Collectors.counting()));
        return new Summary(all.size(), counts.getOrDefault(RecruitmentStatus.SCHEDULED, 0L),
                counts.getOrDefault(RecruitmentStatus.OPEN, 0L), counts.getOrDefault(RecruitmentStatus.CLOSED, 0L),
                counts.getOrDefault(RecruitmentStatus.DRAFT, 0L));
    }

    // 지원자 수와 이름은 공고마다 조회하지 않고 한 번씩 모아 읽는다.
    private List<View> views(List<Recruitment> targets, LocalDateTime now) {
        Map<Long, Long> applicants = applicantCounts
                .countByRecruitment(ApplicationStatus.SUBMITTED,
                        targets.stream().map(Recruitment::getId).toList())
                .stream()
                .collect(Collectors.toMap(ApplicantCountRepository.Count::getRecruitmentId,
                        ApplicantCountRepository.Count::getTotal));
        var memberIds = targets.stream()
                .flatMap(r -> Stream.of(r.getCreatedBy(), r.getUpdatedBy()))
                .collect(Collectors.toSet());
        // 표시 이름은 없을 수 있어 toMap 대신 직접 담는다.
        var names = new HashMap<Long, String>();
        members.findAllById(memberIds).forEach(m -> names.put(m.getId(), m.getDisplayName()));
        return targets.stream()
                .map(r -> new View(r, r.statusAt(now), r.daysLeftAt(now).orElse(null),
                        applicants.getOrDefault(r.getId(), 0L), names.get(r.getCreatedBy()),
                        names.get(r.getUpdatedBy())))
                .toList();
    }
}
