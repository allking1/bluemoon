package com.project.bluemoon.billing.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.identity.api.PersonSummary;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Adapter nội bộ trong billing/service tra cứu họ tên cư dân từ {@link PersonDirectory}.
 */
@Component
class BillingPersonLookup {
    private final PersonDirectory personDirectory;

    BillingPersonLookup(PersonDirectory personDirectory) {
        this.personDirectory = personDirectory;
    }

    String resolvePersonNameSnapshot(long personId) {
        PersonSummary summary = personDirectory.getSummary(personId);
        return normalizeFullName(summary, personId);
    }

    Map<Long, String> resolvePersonNameSnapshots(Collection<Long> personIds) {
        if (personIds == null || personIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> normalizedIds = new LinkedHashSet<>();
        for (Long id : personIds) {
            if (id != null && id > 0) {
                normalizedIds.add(id);
            }
        }
        if (normalizedIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, PersonSummary> summaries = personDirectory.findSummariesByIds(normalizedIds);
        if (summaries == null || summaries.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new LinkedHashMap<>();
        for (Map.Entry<Long, PersonSummary> entry : summaries.entrySet()) {
            Long id = entry.getKey();
            if (id != null && entry.getValue() != null) {
                result.put(id, normalizeFullName(entry.getValue(), id));
            }
        }
        return Map.copyOf(result);
    }

    private static String normalizeFullName(PersonSummary summary, long personId) {
        if (summary != null && summary.fullName() != null && !summary.fullName().isBlank()) {
            return summary.fullName().trim();
        }
        return "PERSON-" + personId;
    }
}
