package com.project.bluemoon.billing.repository;

import com.project.bluemoon.billing.entity.InvoiceLineEntity;
import com.project.bluemoon.billing.entity.QuantitySource;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoiceLineRepository extends JpaRepository<InvoiceLineEntity, Long> {

    boolean existsByFeeTypeId(Long feeTypeId);

    @Query("""
            select (count(l) > 0) from InvoiceLineEntity l, FeeTypeEntity f
            where l.invoice.id in :invoiceIds and l.feeTypeId = f.id
              and f.quantitySource = :quantitySource and l.paidAmount < l.amount
            """)
    boolean hasOutstandingParkingFees(@Param("invoiceIds") Collection<Long> invoiceIds,
                                      @Param("quantitySource") QuantitySource quantitySource);

    @Query("""
            select l from InvoiceLineEntity l
            join fetch l.invoice i
            where l.id in :ids
            order by i.id asc, l.id asc
            """)
    List<InvoiceLineEntity> findAllWithInvoiceByIdIn(@Param("ids") Collection<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from InvoiceLineEntity l where l.id in :ids order by l.id asc")
    List<InvoiceLineEntity> lockAllByIdInOrderByIdAsc(@Param("ids") Collection<Long> ids);
}