package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.entity.ParkingCardStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HouseholdRepository extends JpaRepository<Household, Long> {

    boolean existsByCodeIgnoreCase(String code);

    List<Household> findByCreatedByAccountIdIn(Collection<Long> createdByAccountIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from Household h where h.id = :id")
    Optional<Household> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select h from Household h where h.id = :id")
    Optional<Household> findByIdForShare(@Param("id") Long id);

    @Query("""
            select h from Household h
            where (:codePattern is null or lower(h.code) like :codePattern escape '\\')
              and (:status is null or h.status = :status)
            """)
    Page<Household> search(
            @Param("codePattern") String codePattern,
            @Param("status") HouseholdStatus status,
            Pageable pageable);

    @Query("""
            select h.id
            from Household h
            where h.id in :householdIds
              and h.status = :status
            """)
    List<Long> findIdsByIdInAndStatus(
            @Param("householdIds") Collection<Long> householdIds,
            @Param("status") HouseholdStatus status);
    @Query("""
            select (count(p) > 0) from ParkingCard p
            where p.householdId = :householdId
              and (p.status in :statuses or (
                  p.status = com.project.bluemoon.residency.entity.ParkingCardStatus.REVOKED
                  and p.validTo > p.validFrom and p.validTo > :on))
            """)
    boolean hasParkingCardsBlockingClosure(@Param("householdId") long householdId,
                                           @Param("statuses") Collection<ParkingCardStatus> statuses,
                                           @Param("on") LocalDate on);
}
