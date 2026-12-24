package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.ParkingCard;
import com.project.bluemoon.residency.entity.ParkingCardStatus;
import com.project.bluemoon.residency.entity.ParkingVehicleType;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ParkingCardRepository extends JpaRepository<ParkingCard, Long> {
    boolean existsByLicensePlateAndStatusIn(String licensePlate, Collection<ParkingCardStatus> statuses);

    long countByHouseholdIdAndStatus(long householdId, ParkingCardStatus status);

    Page<ParkingCard> findByHouseholdId(long householdId, Pageable pageable);

    @Query("select p.householdId from ParkingCard p where p.id = :id")
    Optional<Long> findHouseholdId(@Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ParkingCard p where p.id = :id")
    Optional<ParkingCard> lockById(@Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select p from ParkingCard p
            where p.licensePlate = :plate and p.status in :statuses
              and (:excludedId is null or p.id <> :excludedId)
              and (p.validTo is null or (p.validTo > p.validFrom and p.validTo > :from))
            order by p.id asc
            """)
    List<ParkingCard> lockOverlappingPeriods(@Param("plate") String plate,
                                              @Param("statuses") Collection<ParkingCardStatus> statuses,
                                              @Param("excludedId") Long excludedId,
                                              @Param("from") LocalDate from);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select p from ParkingCard p
            where p.cardNumber = :number and p.status = :status
              and p.validTo > p.validFrom and p.validTo > :from
            order by p.id asc
            """)
    List<ParkingCard> lockCardsWithOverlappingNumber(@Param("number") String number,
                                                      @Param("status") ParkingCardStatus status,
                                                      @Param("from") LocalDate from);

    @Query("""
            select p from ParkingCard p
            where p.householdId = :householdId and p.status = :status
              and (:from is null or p.validFrom >= :from or p.validTo is null or p.validTo >= :from)
            order by p.id asc
            """)
    List<ParkingCard> findCardsBlockingLeave(@Param("householdId") long householdId,
            @Param("status") ParkingCardStatus status, @Param("from") LocalDate from);

    @Query("""
            select p from ParkingCard p
            where p.householdId = :householdId and p.status = :status and p.validFrom >= :from
              and not exists (
                select 1 from HouseholdOccupancy o
                where o.household.id = :householdId and o.id <> :targetId
                  and o.validFrom <= p.validFrom and (o.validTo is null or o.validTo > p.validFrom))
            order by p.id asc
            """)
    List<ParkingCard> findCardsLosingMoveIn(@Param("householdId") long householdId,
                                           @Param("status") ParkingCardStatus status,
                                           @Param("from") LocalDate from,
                                           @Param("targetId") long targetId);

    @Query("""
            select p from ParkingCard p
            where (:householdId is null or p.householdId = :householdId)
              and ((p.suspended = false and p.status in :statuses)
                or (:includeSuspended = true and p.suspended = true))
              and p.vehicleType in :vehicleTypes
              and (:validFromFrom is null or p.validFrom >= :validFromFrom)
              and (:validFromTo is null or p.validFrom <= :validFromTo)
              and (:plate is null or locate(:plate,
                   upper(cast(function('regexp_replace', p.licensePlate, '[[:space:].-]+', '') as String))) > 0)
              and (:number is null or locate(:number, upper(p.cardNumber)) > 0)
              and (:unitId is null or exists (
                select 1 from HouseholdOccupancy o
                where o.household.id = p.householdId and o.unitId = :unitId
                  and o.validFrom <= :today and (o.validTo is null or o.validTo > :today)))
            """)
    Page<ParkingCard> search(@Param("householdId") Long householdId, @Param("statuses") List<ParkingCardStatus> statuses,
                             @Param("includeSuspended") boolean includeSuspended,
                             @Param("vehicleTypes") List<ParkingVehicleType> vehicleTypes, @Param("plate") String plate,
                             @Param("number") String number, @Param("unitId") Long unitId,
                             @Param("today") LocalDate today, @Param("validFromFrom") LocalDate validFromFrom,
                             @Param("validFromTo") LocalDate validFromTo, Pageable pageable);

    interface VehicleCount {
        Long getUnitId();
        ParkingVehicleType getVehicleType();
        long getCardCount();
    }

    @Query("""
            select o.unitId as unitId, p.vehicleType as vehicleType, count(p) as cardCount
            from ParkingCard p join HouseholdOccupancy o on o.household.id = p.householdId
            where o.unitId in :unitIds
              and o.validFrom <= :on and (o.validTo is null or o.validTo > :on)
              and p.status in :statuses
              and p.validFrom <= :on and (p.validTo is null or p.validTo > :on)
            group by o.unitId, p.vehicleType
            """)
    List<VehicleCount> countByUnitOn(@Param("unitIds") Collection<Long> unitIds, @Param("on") LocalDate on,
                                     @Param("statuses") Collection<ParkingCardStatus> statuses);
}
