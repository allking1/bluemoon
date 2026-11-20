package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PersonDirectoryImpl implements PersonDirectory {

    private final PersonRepository personRepository;

    public PersonDirectoryImpl(PersonRepository personRepository) {
        this.personRepository = personRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public void requireExists(Long personId) {
        if (personId == null || personId <= 0 || !personRepository.existsById(personId)) {
            throw new ResourceNotFoundException("Hồ sơ cư dân", "id", personId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsById(Long personId) {
        if (personId == null || personId <= 0) {
            return false;
        }
        return personRepository.existsById(personId);
    }
}
