package com.project.bluemoon.billing.repository;

import com.project.bluemoon.billing.entity.CalculationMethod;
import com.project.bluemoon.billing.entity.FeeTypeEntity;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FeeTypeRepository extends JpaRepository<FeeTypeEntity, Long> {

    boolean existsByFeeCode(String feeCode);

    Optional<FeeTypeEntity> findByFeeCode(String feeCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from FeeTypeEntity f where f.id = :id")
    Optional<FeeTypeEntity> lockById(@Param("id") Long id);

    List<FeeTypeEntity> findAllByMandatoryTrueAndActiveTrueOrderByIdAsc();

    List<FeeTypeEntity> findAllByIdIn(Collection<Long> ids);

    @Query("""
            select f from FeeTypeEntity f
            where (:feeCode is null or upper(f.feeCode) like concat('%', upper(:feeCode), '%') escape '\\')
              and (:method is null or f.calculationMethod = :method)
              and (:mandatory is null or f.mandatory = :mandatory)
              and (:active is null or f.active = :active)
            """)
    Page<FeeTypeEntity> search(
            @Param("feeCode") String feeCode,
            @Param("method") CalculationMethod method,
            @Param("mandatory") Boolean mandatory,
            @Param("active") Boolean active,
            Pageable pageable);
}