package com.project.bluemoon.residency.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "residency_lock")
public class ResidencyLock {

    @EmbeddedId
    private ResidencyLockId id;

    protected ResidencyLock() {
    }

    public ResidencyLock(ResidencyLockId id) {
        this.id = id;
    }

    public ResidencyLockId getId() {
        return id;
    }
}
