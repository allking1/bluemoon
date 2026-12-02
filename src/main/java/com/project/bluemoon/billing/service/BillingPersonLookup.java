package com.project.bluemoon.billing.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Adapter tạm nội bộ trong billing/service để bọc điểm chặn B1 (PersonDirectory.getSummary / findSummariesByIds).
 * Chỉ dùng API đã có sẵn trên main (requireExists / existsById) để biên dịch và kiểm thử ngay.
 */
@Component
class BillingPersonLookup {
    private final PersonDirectory personDirectory;

    BillingPersonLookup(PersonDirectory personDirectory) {
        this.personDirectory = personDirectory;
    }

    String resolvePersonNameSnapshot(long personId) {
        // [BLOCKED-BY-@Phuc: B1] Khi Phuc thêm PersonDirectory.getSummary(personId), đổi hàm này thành:
        // return personDirectory.getSummary(personId).fullName();
        personDirectory.requireExists(personId);
        return "PERSON-" + personId;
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
        // [BLOCKED-BY-@Phuc: B1] Khi Phuc thêm PersonDirectory.findSummariesByIds(personIds), đổi đoạn dưới thành batch lookup:
        Map<Long, String> result = new LinkedHashMap<>();
        for (Long id : normalizedIds) {
            if (personDirectory.existsById(id)) {
                result.put(id, "PERSON-" + id);
            }
        }
        return Map.copyOf(result);
    }
}