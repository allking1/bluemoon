package com.project.bluemoon.collection.repository;

import com.project.bluemoon.collection.entity.PaymentRequestEntity;
import com.project.bluemoon.collection.entity.PaymentRequestStatus;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class PaymentRequestSpecifications {
    private PaymentRequestSpecifications() {}

    public static Specification<PaymentRequestEntity> matches(
            PaymentRequestStatus status, String referenceCode, Long payerPersonId) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (referenceCode != null && !referenceCode.isBlank()) {
                String pattern = "%" + referenceCode.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.like(cb.lower(root.get("referenceCode")), pattern));
            }
            if (payerPersonId != null) {
                predicates.add(cb.equal(root.get("payerPersonId"), payerPersonId));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
