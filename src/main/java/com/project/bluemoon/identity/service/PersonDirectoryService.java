package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.api.PersonSummary;
import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Service chỉ đọc phục vụ giao tiếp liên module qua {@code identity.api.PersonDirectory}.
 * Không kiểm tra {@code CurrentAccount} vì được gọi từ các module khác hoặc event listener chạy nền.
 */
@Service
@Transactional(readOnly = true)
public class PersonDirectoryService {

    private final PersonRepository personRepository;

    public PersonDirectoryService(PersonRepository personRepository) {
        this.personRepository = personRepository;
    }

    public boolean existsById(Long personId) {
        if (personId == null || personId <= 0) {
            return false;
        }
        return personRepository.existsById(personId);
    }

    public void requireExists(Long personId) {
        if (!existsById(personId)) {
            throw new ResourceNotFoundException("Hồ sơ cư dân", "id", personId);
        }
    }

    public PersonSummary getSummary(long personId) {
        if (personId <= 0) {
            throw new ResourceNotFoundException("Hồ sơ cư dân", "id", personId);
        }
        Person person = personRepository.findById(personId)
                .orElseThrow(() -> new ResourceNotFoundException("Hồ sơ cư dân", "id", personId));
        return new PersonSummary(person.getId(), person.getFullName());
    }

    public Map<Long, PersonSummary> findSummariesByIds(Collection<Long> personIds) {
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
        Map<Long, PersonSummary> summaries = new LinkedHashMap<>();
        for (Person person : personRepository.findAllById(normalizedIds)) {
            summaries.put(person.getId(), new PersonSummary(person.getId(), person.getFullName()));
        }
        return Map.copyOf(summaries);
    }
}
