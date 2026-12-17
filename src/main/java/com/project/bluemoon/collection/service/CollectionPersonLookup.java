package com.project.bluemoon.collection.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.identity.api.PersonSummary;
import org.springframework.stereotype.Component;

/**
 * Adapter nội bộ trong collection/service tra cứu họ tên người nộp từ {@link PersonDirectory}.
 */
@Component
class CollectionPersonLookup {
    private final PersonDirectory personDirectory;

    CollectionPersonLookup(PersonDirectory personDirectory) {
        this.personDirectory = personDirectory;
    }

    String resolvePayerNameSnapshot(long personId) {
        PersonSummary summary = personDirectory.getSummary(personId);
        if (summary != null && summary.fullName() != null && !summary.fullName().isBlank()) {
            return summary.fullName().trim();
        }
        return "PERSON-" + personId;
    }
}
