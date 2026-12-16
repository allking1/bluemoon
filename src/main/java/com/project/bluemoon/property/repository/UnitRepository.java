package com.project.bluemoon.property.repository;


import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitStatus;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import java.util.List;
import java.util.Collection;

public interface UnitRepository extends JpaRepository<UnitEntity, Long>, JpaSpecificationExecutor<UnitEntity> {
    boolean existsByUnitCode(String unitCode);
    Optional<UnitEntity> findByUnitCode(String unitCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UnitEntity u where u.id = :id")
    Optional<UnitEntity> lockById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select u from UnitEntity u where u.id = :id")
    Optional<UnitEntity> findByIdForShare(@Param("id") Long id);

    List<UnitEntity> findAllByStatusOrderByIdAsc(UnitStatus status);

    List<UnitEntity> findAllByStatusAndIdInOrderByIdAsc(UnitStatus status, Collection<Long> ids);
}
