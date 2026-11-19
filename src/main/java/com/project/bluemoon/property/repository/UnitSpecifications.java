package com.project.bluemoon.property.repository;

import com.project.bluemoon.property.entity.UnitEntity;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class UnitSpecifications {
    private UnitSpecifications() {}

    public static Specification<UnitEntity> matches(UnitSearchCriteria filter){
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter.unitCode() != null && !filter.unitCode().isBlank()){
                String value = filter.unitCode().trim().toUpperCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
                predicates.add(cb.like(root.get("unitCode"), "%" + value + "%", '\\'));
            }
            if (filter.floorNumber() != null){
                predicates.add(cb.equal(root.get("floorNumber"), filter.floorNumber()));
            }
            if (filter.unitType () != null) {
                predicates.add(cb.equal(root.get("unitType"), filter.unitType()));
            }
            if (filter.status() != null){
                predicates.add(cb.equal(root.get("status"), filter.status()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
