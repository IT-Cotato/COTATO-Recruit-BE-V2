package com.cotato.recruit.domain.recruitment.repository;

import com.cotato.recruit.domain.application.entity.Application;
import com.cotato.recruit.domain.application.enums.ApplicationStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * 공고별 지원자 수 조회. 모집 공고 화면에 필요한 읽기만 하며, 지원서의 저장과 변경은 지원서 도메인이 맡는다.
 */
public interface ApplicantCountRepository extends Repository<Application, Long> {

    interface Count {
        Long getRecruitmentId();

        long getTotal();
    }

    @Query("""
            select a.recruitmentId as recruitmentId, count(a) as total
            from Application a
            where a.status = :status and a.recruitmentId in :recruitmentIds
            group by a.recruitmentId
            """)
    List<Count> countByRecruitment(@Param("status") ApplicationStatus status,
            @Param("recruitmentIds") Collection<Long> recruitmentIds);
}
