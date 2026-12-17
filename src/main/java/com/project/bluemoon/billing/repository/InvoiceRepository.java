package com.project.bluemoon.billing.repository;

import com.project.bluemoon.billing.entity.InvoiceEntity;
import com.project.bluemoon.billing.entity.InvoiceStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoiceRepository
        extends JpaRepository<InvoiceEntity, Long>, JpaSpecificationExecutor<InvoiceEntity> {

    @EntityGraph(attributePaths = "lines")
    @Query("select i from InvoiceEntity i where i.id = :id")
    Optional<InvoiceEntity> findDetailedById(@Param("id") Long id);

    @EntityGraph(attributePaths = "lines")
    List<InvoiceEntity> findAllWithLinesByIdIn(Collection<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InvoiceEntity i where i.id = :id")
    Optional<InvoiceEntity> lockById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InvoiceEntity i where i.id in :ids order by i.id asc")
    List<InvoiceEntity> lockAllByIdInOrderByIdAsc(@Param("ids") Collection<Long> ids);

    boolean existsByUnitIdAndBillingMonthAndStatusIn(
            Long unitId, LocalDate billingMonth, Collection<InvoiceStatus> statuses);

    @Query("""
            select i.unitId from InvoiceEntity i
            where i.billingMonth = :billingMonth
              and i.status in :statuses
            """)
    List<Long> findUnitIdsByBillingMonthAndStatusIn(
            @Param("billingMonth") LocalDate billingMonth,
            @Param("statuses") Collection<InvoiceStatus> statuses);

    Optional<InvoiceEntity> findTopByUnitIdAndBillingMonthOrderByRevisionNumberDesc(
            Long unitId, LocalDate billingMonth);
}