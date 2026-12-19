package com.project.bluemoon.identity.api;

import com.project.bluemoon.identity.service.PersonDirectoryService;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;

@Component
class PersonDirectoryImpl implements PersonDirectory {

    private final PersonDirectoryService personDirectoryService;

    PersonDirectoryImpl(PersonDirectoryService personDirectoryService) {
        this.personDirectoryService = personDirectoryService;
    }

    @Override
    public void requireExists(Long personId) {
        personDirectoryService.requireExists(personId);
    }

    @Override
    public boolean existsById(Long personId) {
        return personDirectoryService.existsById(personId);
    }

    @Override
    public PersonSummary getSummary(long personId) {
        return personDirectoryService.getSummary(personId);
    }

    @Override
    public Map<Long, PersonSummary> findSummariesByIds(Collection<Long> personIds) {
        return personDirectoryService.findSummariesByIds(personIds);
    }
}
