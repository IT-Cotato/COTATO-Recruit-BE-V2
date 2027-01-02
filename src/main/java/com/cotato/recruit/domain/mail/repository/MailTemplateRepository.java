package com.cotato.recruit.domain.mail.repository;

import com.cotato.recruit.domain.mail.entity.MailTemplate;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MailTemplateRepository extends JpaRepository<MailTemplate, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from MailTemplate t where t.id = :id")
    Optional<MailTemplate> findByIdForUpdate(@Param("id") long id);
}
