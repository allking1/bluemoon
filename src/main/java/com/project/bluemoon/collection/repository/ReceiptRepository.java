package com.project.bluemoon.collection.repository;

import com.project.bluemoon.collection.entity.ReceiptEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptRepository extends JpaRepository<ReceiptEntity, Long> {

    List<ReceiptEntity> findAllByPaymentIdOrderByIdAsc(Long paymentId);
}