package com.project.bluemoon.property.repository;

import com.project.bluemoon.property.entity.UnitOwnershipEntity;
import java.time.LocalDate;
import java.util.List;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UnitOwnershipRepository extends JpaRepository<UnitOwnershipEntity, Long> {

    @Query("""
            select o from UnitOwnershipEntity o
            where o.unitId = :unitId
            order by o.validFrom desc, o.id desc
            """)
    List<UnitOwnershipEntity> findAllByUnitIdOrderByTimeline(@Param("unitId") Long unitId);

    @Query("""
            select o from UnitOwnershipEntity o
            where o.unitId = :unitId
              and o.validFrom <= :date
              and (o.validTo is null or o.validTo > :date)
            order by o.validFrom asc, o.id asc
            """)
    List<UnitOwnershipEntity> findEffectiveByUnitIdOnDate(
            @Param("unitId") Long unitId, @Param("date") LocalDate date);

    @Query("""
            select o from UnitOwnershipEntity o
            where o.unitId = :unitId
              and (:validTo is null or o.validFrom < :validTo)
              and (o.validTo is null or o.validTo > :validFrom)
            """)
    List<UnitOwnershipEntity> findOverlappingByUnitId(
            @Param("unitId") Long unitId,
            @Param("validFrom") LocalDate validFrom,
            @Param("validTo") LocalDate validTo);

    @Query("""
            select count(o) > 0 from UnitOwnershipEntity o
            where o.unitId = :unitId
              and o.ownerPersonId = :personId
              and (:validTo is null or o.validFrom < :validTo)
              and (o.validTo is null or o.validTo > :validFrom)
            """)
    boolean existsOverlappingForSameOwner(
            @Param("unitId") Long unitId,
            @Param("personId") Long personId,
            @Param("validFrom") LocalDate validFrom,
            @Param("validTo") LocalDate validTo);
    @Query("""
            select distinct o.ownerPersonId from UnitOwnershipEntity o
            where o.unitId in :unitIds
              and o.validFrom <= :date
              and (o.validTo is null or o.validTo > :date)
            """)
    List<Long> findEffectiveOwnerPersonIdsByUnitIdsOnDate(
            @Param("unitIds") Collection<Long> unitIds,
            @Param("date") LocalDate date);

    @Query("""
            select o from UnitOwnershipEntity o
            where o.unitId in :unitIds
              and o.validFrom <= :date
              and (o.validTo is null or o.validTo > :date)
            order by o.unitId asc, o.validFrom asc, o.id asc
            """)
    List<UnitOwnershipEntity> findEffectiveByUnitIdsOnDate(
            @Param("unitIds") Collection<Long> unitIds, @Param("date") LocalDate date);

    @Query("""
            select distinct o.unitId from UnitOwnershipEntity o
            where o.ownerPersonId = :personId
              and o.validFrom <= :date
              and (o.validTo is null or o.validTo > :date)
            """)
    List<Long> findEffectiveUnitIdsByOwnerPersonIdOnDate(
            @Param("personId") Long personId,
            @Param("date") LocalDate date);
}
