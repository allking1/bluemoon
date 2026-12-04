package com.project.bluemoon.collection.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import org.springframework.stereotype.Component;

/**
 * Adapter tạm nội bộ trong collection/service để bọc điểm chặn B1 (PersonDirectory.getSummary).
 * Cho phép biên dịch, chạy test và commit ngay mà không phải sửa identity/ trước.
 */
@Component
class CollectionPersonLookup {
    private final PersonDirectory personDirectory;

    CollectionPersonLookup(PersonDirectory personDirectory) {
        this.personDirectory = personDirectory;
    }

    String resolvePayerNameSnapshot(long personId) {
        // [BLOCKED-BY-@Phuc: B1] Khi Phuc thêm PersonDirectory.getSummary(personId), đổi hàm này thành:
        // return personDirectory.getSummary(personId).fullName();
        personDirectory.requireExists(personId);
        return "PERSON-" + personId;
    }
}