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
import java.util.Collection;
import java.util.List;

public interface UnitRepository extends JpaRepository<UnitEntity, Long>, JpaSpecificationExecutor<UnitEntity> {
    boolean existsByUnitCode(String unitCode);
    Optional<UnitEntity> findByUnitCode(String unitCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UnitEntity u where u.id = :id")
    Optional<UnitEntity> lockById(@Param("id") Long id);

    @Query("""
            select u.id from UnitEntity u
            where u.status = :status
              and u.floorNumber in :floors
            order by u.id asc
            """)
    List<Long> findIdsByStatusAndFloorNumberIn(
            @Param("status") UnitStatus status,
            @Param("floors") Collection<Short> floors);
    
    @Query("""
            select u.id from UnitEntity u
            where u.status = :status
              and u.id in :ids
            order by u.id asc
            """)
    List<Long> findIdsByStatusAndIdIn(
            @Param("status") UnitStatus status,
            @Param("ids") Collection<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select u from UnitEntity u where u.id = :id")
    Optional<UnitEntity> findByIdForShare(@Param("id") Long id);

    List<UnitEntity> findAllByStatusOrderByIdAsc(UnitStatus status);

    List<UnitEntity> findAllByStatusAndIdInOrderByIdAsc(UnitStatus status, Collection<Long> ids);
}
