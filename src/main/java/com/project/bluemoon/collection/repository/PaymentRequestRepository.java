package com.project.bluemoon.collection.repository;

import com.project.bluemoon.collection.entity.PaymentRequestEntity;
import com.project.bluemoon.collection.entity.PaymentRequestStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRequestRepository
        extends JpaRepository<PaymentRequestEntity, Long>,
                JpaSpecificationExecutor<PaymentRequestEntity> {

    @Query("""
            select distinct r from PaymentRequestEntity r
            left join fetch r.items
            where r.id = :id
            """)
    Optional<PaymentRequestEntity> findDetailedById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PaymentRequestEntity r where r.id = :id")
    Optional<PaymentRequestEntity> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select distinct r from PaymentRequestEntity r
            left join fetch r.items
            where r.id in :ids
            """)
    List<PaymentRequestEntity> findAllWithItemsByIdIn(@Param("ids") Collection<Long> ids);

    @Query("""
            select count(r) from PaymentRequestEntity r
            where r.payerPersonId = :payerPersonId and r.status in :openStatuses and r.expiresAt > :now
              and r.id in (select i.request.id from PaymentRequestItemEntity i where i.campaignId = :campaignId)
            """)
    long countOpenForCampaign(
            @Param("payerPersonId") long payerPersonId,
            @Param("campaignId") long campaignId,
            @Param("openStatuses") Collection<PaymentRequestStatus> openStatuses,
            @Param("now") Instant now);

    boolean existsByReferenceCode(String referenceCode);

    @Query("""
            select distinct r from PaymentRequestEntity r
            left join fetch r.items
            where r.id in (
                select i.request.id from PaymentRequestItemEntity i
                where i.invoiceId = :invoiceId
            )
            order by r.createdAt desc, r.id desc
            """)
    List<PaymentRequestEntity> findAllByInvoiceIdOrderByCreatedDesc(
            @Param("invoiceId") long invoiceId);

    @Query("""
            select distinct r from PaymentRequestEntity r
            left join fetch r.items
            where r.status in :openStatuses
              and r.id in (
                select i.request.id from PaymentRequestItemEntity i
                where i.invoiceId = :invoiceId
            )
            order by r.createdAt desc, r.id desc
            """)
    List<PaymentRequestEntity> findOpenByInvoiceId(
            @Param("invoiceId") long invoiceId,
            @Param("openStatuses") Collection<PaymentRequestStatus> openStatuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from PaymentRequestEntity r
            where r.status in :openStatuses
              and r.id in (
                select i.request.id from PaymentRequestItemEntity i where i.invoiceId = :invoiceId
              )
            order by r.id
            """)
    List<PaymentRequestEntity> lockOpenByInvoiceId(
            @Param("invoiceId") long invoiceId,
            @Param("openStatuses") Collection<PaymentRequestStatus> openStatuses);
}
