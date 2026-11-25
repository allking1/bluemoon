package com.project.bluemoon.residency.service;

import com.project.bluemoon.residency.entity.ResidencyLockType;
import com.project.bluemoon.residency.repository.ResidencyLockRepository;
import org.springframework.stereotype.Component;

/**
 * Serializes cross-household writes for the same Person or Unit in MySQL InnoDB
 * across multiple application instances within the caller's existing transaction.
 */
@Component
class ResidencyLockCoordinator {

    private final ResidencyLockRepository locks;

    ResidencyLockCoordinator(ResidencyLockRepository locks) {
        this.locks = locks;
    }

    void lockPerson(long personId) {
        lock(ResidencyLockType.PERSON, personId);
    }

    void lockUnit(long unitId) {
        lock(ResidencyLockType.UNIT, unitId);
    }

    private void lock(ResidencyLockType lockType, long targetId) {
        locks.upsertAndLock(lockType.name(), targetId);
    }
}
