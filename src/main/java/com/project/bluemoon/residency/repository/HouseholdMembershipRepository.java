package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.HouseholdMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;

public interface HouseholdMembershipRepository extends JpaRepository<HouseholdMembership, Long> {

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
