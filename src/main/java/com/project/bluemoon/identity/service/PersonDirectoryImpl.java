package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import org.springframework.stereotype.Service;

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
}
