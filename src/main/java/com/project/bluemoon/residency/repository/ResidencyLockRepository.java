package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.ResidencyLock;
import com.project.bluemoon.residency.entity.ResidencyLockId;
import com.project.bluemoon.residency.entity.ResidencyLockType;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ResidencyLockRepository extends JpaRepository<ResidencyLock, ResidencyLockId> {

    /**
     * Atomically creates (if absent) and X-locks the row in the caller's current transaction,
     * holding the InnoDB record lock until commit or rollback without borrowing a second connection.
     */
    @Modifying
    @Query(value = """
            INSERT INTO residency_lock (lock_type, target_id)
            VALUES (:lockType, :targetId)
            ON DUPLICATE KEY UPDATE target_id = :targetId
            """, nativeQuery = true)
    void upsertAndLock(@Param("lockType") String lockType, @Param("targetId") long targetId);

    void deleteByIdLockTypeAndIdTargetIdIn(ResidencyLockType lockType, Collection<Long> targetIds);
}
