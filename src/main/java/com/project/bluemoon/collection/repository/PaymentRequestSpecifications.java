package com.project.bluemoon.collection.repository;

import com.project.bluemoon.collection.entity.PaymentRequestEntity;
import com.project.bluemoon.collection.entity.PaymentRequestItemEntity;
import com.project.bluemoon.collection.entity.PaymentRequestStatus;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class PaymentRequestSpecifications {
    private PaymentRequestSpecifications() {}

    public static Specification<PaymentRequestEntity> matches(
            PaymentRequestStatus status, String referenceCode, Long payerPersonId, Long campaignId, Instant now) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status == PaymentRequestStatus.PENDING) {
                predicates.add(cb.equal(root.get("status"), PaymentRequestStatus.PENDING));
                predicates.add(cb.greaterThan(root.<Instant>get("expiresAt"), now));
            } else if (status == PaymentRequestStatus.EXPIRED) {
                predicates.add(cb.or(
                        cb.equal(root.get("status"), PaymentRequestStatus.EXPIRED),
                        cb.and(cb.equal(root.get("status"), PaymentRequestStatus.PENDING),
                                cb.lessThanOrEqualTo(root.<Instant>get("expiresAt"), now))));
            } else if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (referenceCode != null && !referenceCode.isBlank()) {
                String escaped = referenceCode.trim().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
                predicates.add(cb.like(cb.lower(root.get("referenceCode")), "%" + escaped + "%", '\\'));
            }
            if (payerPersonId != null) {
                predicates.add(cb.equal(root.get("payerPersonId"), payerPersonId));
            }
            if (campaignId != null) {
                var matchingItem = query.subquery(Integer.class);
                var item = matchingItem.from(PaymentRequestItemEntity.class);
                matchingItem.select(cb.literal(1)).where(
                        cb.equal(item.get("request"), root),
                        cb.equal(item.get("campaignId"), campaignId));
                predicates.add(cb.exists(matchingItem));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
