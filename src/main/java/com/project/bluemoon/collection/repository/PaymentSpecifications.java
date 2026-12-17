package com.project.bluemoon.collection.repository;

import com.project.bluemoon.collection.entity.PaymentEntity;
import com.project.bluemoon.collection.entity.PaymentMethod;
import com.project.bluemoon.collection.entity.PaymentStatus;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class PaymentSpecifications {
    private PaymentSpecifications() {}

    public static Specification<PaymentEntity> matches(
            PaymentStatus status,
            PaymentMethod paymentMethod,
            Long payerPersonId,
            Instant receivedFrom,
            Instant receivedTo,
            String paymentNumber) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (paymentMethod != null) {
                predicates.add(cb.equal(root.get("paymentMethod"), paymentMethod));
            }
            if (payerPersonId != null) {
                predicates.add(cb.equal(root.get("payerPersonId"), payerPersonId));
            }
            if (receivedFrom != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("receivedAt"), receivedFrom));
            }
            if (receivedTo != null) {
                predicates.add(cb.lessThan(root.get("receivedAt"), receivedTo));
            }
            if (paymentNumber != null && !paymentNumber.isBlank()) {
                String escaped = paymentNumber.trim().toUpperCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
                predicates.add(cb.like(root.get("paymentNumber"), "%" + escaped + "%", '\\'));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}