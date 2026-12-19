package com.project.bluemoon.collection.repository;

import com.project.bluemoon.collection.entity.PaymentEntity;
import com.project.bluemoon.collection.entity.PaymentStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository
        extends JpaRepository<PaymentEntity, Long>, JpaSpecificationExecutor<PaymentEntity> {

    @EntityGraph(attributePaths = "receipts")
    @Query("select p from PaymentEntity p where p.id = :id")
    Optional<PaymentEntity> findDetailedById(@Param("id") Long id);

    @EntityGraph(attributePaths = "receipts")
    List<PaymentEntity> findAllWithReceiptsByIdIn(Collection<Long> ids);

    @EntityGraph(attributePaths = "receipts")
    Optional<PaymentEntity> findDetailedByRecordedByAccountIdAndIdempotencyKey(
            Long recordedByAccountId, String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentEntity p where p.id = :id")
    Optional<PaymentEntity> lockById(@Param("id") Long id);

    @Query("select p.status from PaymentEntity p where p.id = :id")
    Optional<PaymentStatus> findStatusById(@Param("id") Long id);

    @Query("select p.id as id, p.status as status from PaymentEntity p where p.id in :ids")
    List<PaymentStatusRow> findStatusesByIdIn(@Param("ids") Collection<Long> ids);

    interface PaymentStatusRow {
        Long getId();
        PaymentStatus getStatus();
    }
}
