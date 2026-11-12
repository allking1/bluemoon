package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.MemberRole;
import java.util.Optional;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;

public interface HouseholdMembershipRepository extends JpaRepository<HouseholdMembership, Long> {

    Optional<HouseholdMembership> findByHousehold_IdAndRoleAndValidToIsNull(
            Long householdId, MemberRole role);

    Page<HouseholdMembership> findByHousehold_Id(Long householdId, Pageable pageable);

    List<HouseholdMembership> findByHousehold_IdOrderByValidFromAscIdAsc(Long householdId);

    List<HouseholdMembership> findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(
            Long householdId, MemberRole role);

    Optional<HouseholdMembership> findByIdAndHousehold_Id(Long id, Long householdId);

    @Query("""
            select (count(m) > 0)
            from HouseholdMembership m
            where m.personId = :personId
              and (m.validTo is null or m.validTo > :validFrom)
            """)
    boolean hasMembershipOverlappingOpenEndedPeriod(
            @Param("personId") Long personId,
            @Param("validFrom") LocalDate validFrom);
}
