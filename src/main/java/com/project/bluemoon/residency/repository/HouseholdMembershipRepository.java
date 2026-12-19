package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.entity.MemberRole;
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

public interface HouseholdMembershipRepository extends JpaRepository<HouseholdMembership, Long> {

    Optional<HouseholdMembership> findByHousehold_IdAndRoleAndValidToIsNull(
            Long householdId, MemberRole role);

    Page<HouseholdMembership> findByHousehold_Id(Long householdId, Pageable pageable);

    List<HouseholdMembership> findByHousehold_IdOrderByValidFromAscIdAsc(Long householdId);

    List<HouseholdMembership> findByHousehold_IdIn(Collection<Long> householdIds);

    List<HouseholdMembership> findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(
            Long householdId, MemberRole role);

    @Query("""
            select m
            from HouseholdMembership m
            where m.household.id in :householdIds
              and m.role = :role
            order by m.household.id asc, m.validFrom asc, m.id asc
            """)
    List<HouseholdMembership> findByHouseholdIdsAndRoleOrdered(
            @Param("householdIds") Collection<Long> householdIds,
            @Param("role") MemberRole role);

    @Query("""
            select min(m.validFrom)
            from HouseholdMembership m
            where m.household.id = :householdId
              and m.role = :role
            """)
    Optional<LocalDate> findEarliestValidFromByHouseholdIdAndRole(
            @Param("householdId") Long householdId,
            @Param("role") MemberRole role);

    Optional<HouseholdMembership> findByIdAndHousehold_Id(Long id, Long householdId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from HouseholdMembership m where m.id = :id and m.household.id = :householdId")
    Optional<HouseholdMembership> findByIdAndHouseholdIdForUpdate(
            @Param("id") Long id, @Param("householdId") Long householdId);

    List<HouseholdMembership> findByOriginChangeId(Long originChangeId);

    @Query("""
            select m.id
            from HouseholdMembership m
            where m.personId = :personId
              and m.id <> :excludedMembershipId
              and (m.validTo is null or m.validTo > :validFrom)
            """)
    List<Long> findOtherOverlappingOpenEndedPeriodIds(
            @Param("personId") Long personId,
            @Param("excludedMembershipId") Long excludedMembershipId,
            @Param("validFrom") LocalDate validFrom);

    @Query("""
            select m.id
            from HouseholdMembership m
            where m.personId = :personId
              and (m.validTo is null or m.validTo > :validFrom)
            """)
    List<Long> findOverlappingOpenEndedPeriodIds(
            @Param("personId") Long personId,
            @Param("validFrom") LocalDate validFrom);

    @Query("""
            select distinct m.personId
            from HouseholdMembership m
            where m.household.id in :householdIds
              and m.household.status = :householdStatus
              and m.validFrom <= :effectiveOn
              and (m.validTo is null or m.validTo > :effectiveOn)
            """)
    List<Long> findDistinctActiveMemberPersonIdsByHouseholdIds(
            @Param("householdIds") Collection<Long> householdIds,
            @Param("householdStatus") HouseholdStatus householdStatus,
            @Param("effectiveOn") LocalDate effectiveOn);

    @Query("""
            select m
            from HouseholdMembership m
            join fetch m.household h
            where m.personId = :personId
              and h.status = :householdStatus
              and m.validFrom <= :effectiveOn
              and (m.validTo is null or m.validTo > :effectiveOn)
            order by m.validFrom asc, m.id asc
            """)
    List<HouseholdMembership> findEffectiveMembershipsByPersonId(
            @Param("personId") Long personId,
            @Param("householdStatus") HouseholdStatus householdStatus,
            @Param("effectiveOn") LocalDate effectiveOn);

    @Query("""
            select m
            from HouseholdMembership m
            where m.household.id = :householdId
              and m.validFrom <= :effectiveOn
              and (m.validTo is null or m.validTo > :effectiveOn)
            order by case when m.role = com.project.bluemoon.residency.entity.MemberRole.HEAD then 0 else 1 end,
                     m.validFrom asc,
                     m.id asc
            """)
    List<HouseholdMembership> findEffectiveByHouseholdId(
            @Param("householdId") Long householdId,
            @Param("effectiveOn") LocalDate effectiveOn);

    @Query("""
            select m.household.id
            from HouseholdMembership m
            where m.personId = :personId
              and m.household.status = :householdStatus
              and m.validFrom <= :effectiveOn
              and (m.validTo is null or m.validTo > :effectiveOn)
            order by m.validFrom asc, m.id asc
            """)
    List<Long> findActiveHouseholdIdsByPersonId(
            @Param("personId") Long personId,
            @Param("householdStatus") HouseholdStatus householdStatus,
            @Param("effectiveOn") LocalDate effectiveOn);
}
