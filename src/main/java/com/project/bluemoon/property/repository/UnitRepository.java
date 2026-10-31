package com.project.bluemoon.property.repository;


import com.project.bluemoon.property.entity.UnitEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;


public interface UnitRepository extends JpaRepository<UnitEntity, Long> {
    boolean existsByUnitCode(String unitCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UnitEntity u where u.id = :id")
    Optional<UnitEntity> lockById(@Param("id") Long id);
}
