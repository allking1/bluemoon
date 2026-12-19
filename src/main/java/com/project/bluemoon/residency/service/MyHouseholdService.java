package com.project.bluemoon.residency.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.identity.api.PersonSummary;
import com.project.bluemoon.property.api.UnitLookup;
import com.project.bluemoon.property.api.UnitSummary;
import com.project.bluemoon.residency.dto.response.HouseholdResponse;
import com.project.bluemoon.residency.dto.response.MyHouseholdMemberResponse;
import com.project.bluemoon.residency.dto.response.MyHouseholdOccupancyResponse;
import com.project.bluemoon.residency.dto.response.MyHouseholdResponse;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.HouseholdOccupancy;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.entity.MemberRole;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.time.TimeConstants;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Self-service read flow for an active resident ({@code USER}) to view their current active
 * household, current effective members, and current effective occupancy.
 */
@Service
@Transactional(readOnly = true)
public class MyHouseholdService {

    private final HouseholdMembershipRepository memberships;
    private final HouseholdOccupancyRepository occupancies;
    private final PersonDirectory persons;
    private final UnitLookup unitLookup;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    public MyHouseholdService(
            HouseholdMembershipRepository memberships,
            HouseholdOccupancyRepository occupancies,
            PersonDirectory persons,
            UnitLookup unitLookup,
            CurrentAccount currentAccount,
            Clock clock) {
        this.memberships = memberships;
        this.occupancies = occupancies;
        this.persons = persons;
        this.unitLookup = unitLookup;
        this.currentAccount = currentAccount;
        this.clock = clock;
    }

    public MyHouseholdResponse getMyHousehold() {
        CurrentAccount.ActiveAccount actor = currentAccount.requireActiveAccount("USER");
        if (actor.personId() == null) {
            return MyHouseholdResponse.notInHousehold();
        }

        LocalDate today = LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));
        List<HouseholdMembership> myActiveMemberships = memberships.findEffectiveMembershipsByPersonId(
                actor.personId(), HouseholdStatus.ACTIVE, today);
        if (myActiveMemberships.isEmpty()) {
            return MyHouseholdResponse.notInHousehold();
        }

        HouseholdMembership myMembership = myActiveMemberships.getFirst();
        Household household = myMembership.getHousehold();
        List<HouseholdMembership> effectiveMembers = memberships.findEffectiveByHouseholdId(
                household.getId(), today);

        List<Long> memberPersonIds = effectiveMembers.stream()
                .map(HouseholdMembership::getPersonId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, PersonSummary> personSummaries = memberPersonIds.isEmpty()
                ? Map.of()
                : persons.findSummariesByIds(memberPersonIds);

        HouseholdMembership currentHead = effectiveMembers.stream()
                .filter(m -> m.getRole() == MemberRole.HEAD)
                .findFirst()
                .orElse(null);
        HouseholdResponse householdResponse = new HouseholdResponse(
                household.getId(),
                household.getCode(),
                household.getStatus(),
                currentHead != null ? currentHead.getId() : null,
                currentHead != null ? currentHead.getPersonId() : null,
                currentHead != null ? currentHead.getValidFrom() : null,
                household.getClosedOn(),
                household.getCreatedAt());

        List<MyHouseholdMemberResponse> memberResponses = effectiveMembers.stream()
                .map(m -> toMemberResponse(m, personSummaries.get(m.getPersonId())))
                .toList();

        MyHouseholdOccupancyResponse currentOccupancy = resolveCurrentOccupancy(household.getId(), today);

        return new MyHouseholdResponse(
                true,
                householdResponse,
                myMembership.getId(),
                myMembership.getRole(),
                memberResponses,
                currentOccupancy);
    }

    private MyHouseholdOccupancyResponse resolveCurrentOccupancy(long householdId, LocalDate today) {
        List<HouseholdOccupancy> activeOccupancies = occupancies.findEffectiveByHouseholdId(householdId, today);
        if (activeOccupancies.isEmpty()) {
            return null;
        }
        HouseholdOccupancy occupancy = activeOccupancies.getFirst();
        UnitSummary unit = unitLookup.findSummary(occupancy.getUnitId());
        return new MyHouseholdOccupancyResponse(
                occupancy.getId(),
                occupancy.getUnitId(),
                unit.unitCode(),
                unit.unitType(),
                occupancy.getValidFrom(),
                occupancy.getValidTo());
    }

    private static MyHouseholdMemberResponse toMemberResponse(
            HouseholdMembership membership, PersonSummary person) {
        return new MyHouseholdMemberResponse(
                membership.getId(),
                membership.getPersonId(),
                person != null ? person.fullName() : null,
                membership.getRole(),
                membership.getRelationshipToHead(),
                membership.getValidFrom(),
                membership.getValidTo());
    }
}
