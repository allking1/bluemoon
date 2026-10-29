package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.repository.IdentityReferenceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityReferenceService {

    private final IdentityReferenceRepository identityReferenceRepository;

    public IdentityReferenceService(IdentityReferenceRepository identityReferenceRepository) {
        this.identityReferenceRepository = identityReferenceRepository;
    }

    @Transactional(readOnly = true)
    public boolean personExists(Long personId) {
        return identityReferenceRepository.personExists(personId);
    }

    @Transactional(readOnly = true)
    public boolean accountExists(Long accountId) {
        return identityReferenceRepository.accountExists(accountId);
    }
}
