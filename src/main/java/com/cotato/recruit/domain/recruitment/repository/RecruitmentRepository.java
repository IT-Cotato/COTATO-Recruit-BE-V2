package com.cotato.recruit.domain.recruitment.repository;

import com.cotato.recruit.domain.recruitment.entity.Recruitment;
import org.springframework.data.jpa.repository.JpaRepository;

/** 모집 공고의 저장소. 상태 계산이나 검증은 하지 않는다. */
public interface RecruitmentRepository extends JpaRepository<Recruitment, Long> {
}
