package com.cotato.recruit.domain.recruitment.repository;

import com.cotato.recruit.domain.recruitment.entity.Recruitment;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 모집 공고의 저장소. 상태 계산이나 검증은 하지 않는다. */
public interface RecruitmentRepository extends JpaRepository<Recruitment, Long> {

    List<Recruitment> findAllByDeletedAtIsNull();

    Optional<Recruitment> findByIdAndDeletedAtIsNull(Long id);

    // 동시에 들어온 변경은 잠금으로 차례를 세워, 뒤의 요청이 앞의 결과를 보고 판단하게 한다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Recruitment r where r.id = :id and r.deletedAt is null")
    Optional<Recruitment> findForUpdate(@Param("id") long id);
}
