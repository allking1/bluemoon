package com.project.bluemoon.contribution.repository;

import com.project.bluemoon.contribution.entity.ContributionCampaign;
import com.project.bluemoon.contribution.entity.ContributionCampaignStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContributionCampaignRepository extends JpaRepository<ContributionCampaign, Long> {

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ContributionCampaign c where c.id = :id")
    Optional<ContributionCampaign> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select c from ContributionCampaign c where c.id = :id")
    Optional<ContributionCampaign> findByIdForShare(@Param("id") Long id);

    @Query("""
            select c from ContributionCampaign c
            where (:codePattern is null or lower(c.code) like :codePattern escape '\\')
              and (:namePattern is null or lower(c.name) like :namePattern escape '\\')
              and (:status is null or c.status = :status)
              and (:includeDraft = true or c.status <> com.project.bluemoon.contribution.entity.ContributionCampaignStatus.DRAFT)
              and (:effectiveOn is null
                   or (c.startsOn <= :effectiveOn
                       and (c.endsOn is null or c.endsOn > :effectiveOn)))
            """)
    Page<ContributionCampaign> search(
            @Param("codePattern") String codePattern,
            @Param("namePattern") String namePattern,
            @Param("status") ContributionCampaignStatus status,
            @Param("includeDraft") boolean includeDraft,
            @Param("effectiveOn") LocalDate effectiveOn,
            Pageable pageable);
}
