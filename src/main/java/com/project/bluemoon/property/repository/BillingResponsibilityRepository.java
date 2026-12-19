package com.project.bluemoon.property.repository;

import com.project.bluemoon.property.entity.BillingResponsibilityEntity;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillingResponsibilityRepository
        extends JpaRepository<BillingResponsibilityEntity, Long> {

    @Query("""
            select r from BillingResponsibilityEntity r
            where r.unitId = :unitId
            order by r.validFrom desc, r.id desc
            """)
    List<BillingResponsibilityEntity> findAllByUnitIdOrderByTimeline(@Param("unitId") Long unitId);

    @Query("""
            select r from BillingResponsibilityEntity r
            where r.unitId = :unitId
              and r.validFrom <= :date
              and (r.validTo is null or r.validTo > :date)
            """)
    Optional<BillingResponsibilityEntity> findEffectiveByUnitIdOnDate(
            @Param("unitId") Long unitId, @Param("date") LocalDate date);

    @Query("""
            select count(r) > 0 from BillingResponsibilityEntity r
            where r.unitId = :unitId
              and (:validTo is null or r.validFrom < :validTo)
              and (r.validTo is null or r.validTo > :validFrom)
            """)
    boolean existsOverlappingByUnitId(
            @Param("unitId") Long unitId,
            @Param("validFrom") LocalDate validFrom,
            @Param("validTo") LocalDate validTo);

    @Query("""
            select count(r) > 0 from BillingResponsibilityEntity r
            where r.ownershipId = :ownershipId
              and (r.validFrom >= :validTo or r.validTo is null or r.validTo > :validTo)
            """)
    boolean existsByOwnershipIdExceedingEnd(
            @Param("ownershipId") Long ownershipId,
            @Param("validTo") LocalDate validTo);
    @Query("""
            select distinct r.responsiblePersonId from BillingResponsibilityEntity r
            where r.unitId in :unitIds
              and r.validFrom <= :date
              and (r.validTo is null or r.validTo > :date)
            """)
    List<Long> findEffectiveResponsiblePersonIdsByUnitIdsOnDate(
            @Param("unitIds") Collection<Long> unitIds,
            @Param("date") LocalDate date);

    @Query("""
            select r from BillingResponsibilityEntity r
            where r.unitId in :unitIds
              and r.validFrom <= :date
              and (r.validTo is null or r.validTo > :date)
            """)
    List<BillingResponsibilityEntity> findEffectiveByUnitIdsOnDate(
            @Param("unitIds") Collection<Long> unitIds,
            @Param("date") LocalDate date);

    @Query("""
            select distinct r.unitId from BillingResponsibilityEntity r
            where r.responsiblePersonId = :personId
              and r.validFrom <= :date
              and (r.validTo is null or r.validTo > :date)
            """)
    List<Long> findEffectiveUnitIdsByResponsiblePersonIdOnDate(
            @Param("personId") Long personId,
            @Param("date") LocalDate date);
}
