package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HouseholdRepository extends JpaRepository<Household, Long> {

    boolean existsByCodeIgnoreCase(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from Household h where h.id = :id")
    Optional<Household> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select h from Household h
            where (:code is null or lower(h.code) like lower(concat('%', :code, '%')))
              and (:status is null or h.status = :status)
            """)
    Page<Household> search(
            @Param("code") String code,
            @Param("status") HouseholdStatus status,
            Pageable pageable);
}
