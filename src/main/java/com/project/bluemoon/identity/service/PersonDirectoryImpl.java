package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.identity.api.PersonSummary;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Map;

@Service
class PersonDirectoryImpl implements PersonDirectory {

    private final PersonService personService;

    PersonDirectoryImpl(PersonService personService) {
        this.personService = personService;
    }

    @Override
    public void requireExists(Long personId) {
        personService.requireExists(personId);
    }

    @Override
    public boolean existsById(Long personId) {
        return personService.existsById(personId);
    }

    @Override
    public PersonSummary getSummary(long personId) {
        return personService.getSummary(personId);
    }

    @Override
    public Map<Long, PersonSummary> findSummariesByIds(Collection<Long> personIds) {
        return personService.findSummariesByIds(personIds);
    }
}
