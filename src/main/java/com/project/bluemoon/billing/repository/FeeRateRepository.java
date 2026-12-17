package com.project.bluemoon.billing.repository;

import com.project.bluemoon.billing.entity.FeeRateEntity;
import com.project.bluemoon.property.api.UnitType;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FeeRateRepository extends JpaRepository<FeeRateEntity, Long> {

    boolean existsByFeeTypeId(Long feeTypeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from FeeRateEntity r where r.id = :id and r.feeTypeId = :feeTypeId")
    Optional<FeeRateEntity> lockByIdAndFeeTypeId(
            @Param("id") Long id,
            @Param("feeTypeId") Long feeTypeId);

    @Query("""
            select r from FeeRateEntity r
            where r.feeTypeId = :feeTypeId
              and (:unitType is null or r.unitType = :unitType)
              and (:effectiveOn is null
                   or (r.validFrom <= :effectiveOn and (r.validTo is null or r.validTo > :effectiveOn)))
            order by r.unitType asc, r.validFrom desc, r.id desc
            """)
    List<FeeRateEntity> searchByFeeType(
            @Param("feeTypeId") Long feeTypeId,
            @Param("unitType") UnitType unitType,
            @Param("effectiveOn") LocalDate effectiveOn);

    @Query("""
            select count(r) > 0 from FeeRateEntity r
            where r.feeTypeId = :feeTypeId
              and r.unitType = :unitType
              and (:validTo is null or r.validFrom < :validTo)
              and (r.validTo is null or r.validTo > :validFrom)
            """)
    boolean existsOverlapping(
            @Param("feeTypeId") Long feeTypeId,
            @Param("unitType") UnitType unitType,
            @Param("validFrom") LocalDate validFrom,
            @Param("validTo") LocalDate validTo);

    @Query("""
            select r from FeeRateEntity r
            where r.feeTypeId = :feeTypeId
              and r.unitType = :unitType
              and r.validFrom <= :date
              and (r.validTo is null or r.validTo > :date)
            """)
    Optional<FeeRateEntity> findEffectiveRate(
            @Param("feeTypeId") Long feeTypeId,
            @Param("unitType") UnitType unitType,
            @Param("date") LocalDate date);

    @Query("""
            select r from FeeRateEntity r
            where r.feeTypeId in :feeTypeIds
              and r.validFrom <= :date
              and (r.validTo is null or r.validTo > :date)
            """)
    List<FeeRateEntity> findAllEffectiveRatesForTypesOnDate(
            @Param("feeTypeIds") Collection<Long> feeTypeIds,
            @Param("date") LocalDate date);
}