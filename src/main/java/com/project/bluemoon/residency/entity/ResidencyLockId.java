package com.project.bluemoon.residency.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class ResidencyLockId implements Serializable {

    @Enumerated(EnumType.STRING)
    @Column(name = "lock_type", nullable = false, length = 16)
    private ResidencyLockType lockType;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    protected ResidencyLockId() {
    }

    public ResidencyLockId(ResidencyLockType lockType, Long targetId) {
        this.lockType = lockType;
        this.targetId = targetId;
    }

    public ResidencyLockType getLockType() {
        return lockType;
    }

    public Long getTargetId() {
        return targetId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ResidencyLockId that)) {
            return false;
        }
        return lockType == that.lockType && Objects.equals(targetId, that.targetId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(lockType, targetId);
    }
}
