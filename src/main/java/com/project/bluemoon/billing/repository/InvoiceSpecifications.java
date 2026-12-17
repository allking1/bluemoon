package com.project.bluemoon.billing.repository;

import com.project.bluemoon.billing.entity.InvoiceEntity;
import com.project.bluemoon.billing.entity.InvoiceStatus;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class InvoiceSpecifications {
    private InvoiceSpecifications() {}

    public static Specification<InvoiceEntity> matches(
            Long unitId,
            Long billedPersonId,
            LocalDate billingMonth,
            InvoiceStatus status,
            Collection<InvoiceStatus> allowedStatuses,
            String unitCode) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (unitId != null) {
                predicates.add(cb.equal(root.get("unitId"), unitId));
            }
            if (billedPersonId != null) {
                predicates.add(cb.equal(root.get("billedPersonId"), billedPersonId));
            }
            if (billingMonth != null) {
                predicates.add(cb.equal(root.get("billingMonth"), billingMonth));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (allowedStatuses != null && !allowedStatuses.isEmpty()) {
                predicates.add(root.get("status").in(allowedStatuses));
            }
            if (unitCode != null && !unitCode.isBlank()) {
                String escaped = unitCode.trim().toUpperCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
                predicates.add(cb.like(root.get("unitCodeSnapshot"), "%" + escaped + "%", '\\'));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}