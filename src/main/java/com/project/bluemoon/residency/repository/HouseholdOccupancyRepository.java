package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.HouseholdOccupancy;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HouseholdOccupancyRepository extends JpaRepository<HouseholdOccupancy, Long> {
    Optional<HouseholdOccupancy> findByHousehold_IdAndValidToIsNull(Long householdId);
    Optional<HouseholdOccupancy> findByIdAndHousehold_Id(Long id, Long householdId);
    List<HouseholdOccupancy> findByHousehold_IdIn(Collection<Long> householdIds);

    List<HouseholdOccupancy> findByHousehold_Id(long householdId);

    @Query("""
            select o from HouseholdOccupancy o
            where o.household.id = :householdId
              and (:on is null or (o.validFrom <= :on and (o.validTo is null or o.validTo > :on)))
            """)
    Page<HouseholdOccupancy> pageForHousehold(@Param("householdId") long householdId,
                                               @Param("on") LocalDate on, Pageable pageable);

    @Query("""
            select o from HouseholdOccupancy o
            where o.unitId = :unitId
              and (:on is null or (o.validFrom <= :on and (o.validTo is null or o.validTo > :on)))
            """)
    Page<HouseholdOccupancy> pageForUnit(@Param("unitId") long unitId,
                                          @Param("on") LocalDate on, Pageable pageable);

    @Query("""
            select o.id from HouseholdOccupancy o
            where o.household.id = :householdId
              and (o.validTo is null or o.validTo > :fromDate)
            """)
    List<Long> findHouseholdOverlappingOpenEndIds(@Param("householdId") long householdId,
                                                  @Param("fromDate") LocalDate fromDate);

    @Query("""
            select o.id from HouseholdOccupancy o
            where o.unitId = :unitId
              and o.id <> :excludedId
              and (o.validTo is null or o.validTo > :fromDate)
            """)
    List<Long> findUnitOverlappingOpenEndExceptIds(@Param("unitId") long unitId,
                                                   @Param("excludedId") long excludedId,
                                                   @Param("fromDate") LocalDate fromDate);

    @Query("""
            select o.id from HouseholdOccupancy o
            where o.unitId = :unitId
              and (o.validTo is null or o.validTo > :fromDate)
            """)
    List<Long> findUnitOverlappingOpenEndIds(@Param("unitId") long unitId,
                                             @Param("fromDate") LocalDate fromDate);

    @Query("""
            select o.id from HouseholdOccupancy o
            where o.household.id = :householdId and o.id <> :excludedId
              and (o.validTo is null or o.validTo > :fromDate)
            """)
    List<Long> findHouseholdOverlappingOpenEndExceptIds(@Param("householdId") long householdId,
                                                        @Param("excludedId") long excludedId,
                                                        @Param("fromDate") LocalDate fromDate);

    @Query("""
            select (count(o) > 0) from HouseholdOccupancy o
            where o.household.id = :householdId
              and (o.validTo is null or o.validTo > :closedOn)
            """)
    boolean hasOccupancyAfter(@Param("householdId") long householdId,
                               @Param("closedOn") LocalDate closedOn);

    @Query("""
            select distinct m.personId
            from HouseholdOccupancy o
            join o.household h
            join HouseholdMembership m on m.household = h
            where o.unitId in :unitIds
              and h.status = :householdStatus
              and o.validFrom <= :effectiveOn
              and (o.validTo is null or o.validTo > :effectiveOn)
              and m.validFrom <= :effectiveOn
              and (m.validTo is null or m.validTo > :effectiveOn)
            """)
    List<Long> findDistinctActiveResidentPersonIdsByUnitIds(
            @Param("unitIds") Collection<Long> unitIds,
            @Param("householdStatus") HouseholdStatus householdStatus,
            @Param("effectiveOn") LocalDate effectiveOn);

    @Query("""
            select o
            from HouseholdOccupancy o
            where o.household.id = :householdId
              and o.validFrom <= :effectiveOn
              and (o.validTo is null or o.validTo > :effectiveOn)
            order by o.validFrom asc, o.id asc
            """)
    List<HouseholdOccupancy> findEffectiveByHouseholdId(
            @Param("householdId") long householdId,
            @Param("effectiveOn") LocalDate effectiveOn);

    @Query("""
            select distinct o.unitId
            from HouseholdOccupancy o
            join o.household h
            join HouseholdMembership m on m.household = h
            where m.personId = :personId
              and h.status = :householdStatus
              and o.validFrom <= :effectiveOn
              and (o.validTo is null or o.validTo > :effectiveOn)
              and m.validFrom <= :effectiveOn
              and (m.validTo is null or m.validTo > :effectiveOn)
            """)
    List<Long> findDistinctActiveUnitIdsByResidentPersonId(
            @Param("personId") long personId,
            @Param("householdStatus") HouseholdStatus householdStatus,
            @Param("effectiveOn") LocalDate effectiveOn);
}
