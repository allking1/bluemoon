package com.project.bluemoon.residency.service;

import com.project.bluemoon.identity.service.IdentityReferenceService;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.response.HouseholdResponse;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Service
public class HouseholdService {

    private final HouseholdRepository householdRepository;
    private final HouseholdMembershipRepository membershipRepository;
    private final IdentityReferenceService identityReferenceService;
    private final Clock clock;

    public HouseholdService(
            HouseholdRepository householdRepository,
            HouseholdMembershipRepository membershipRepository,
            IdentityReferenceService identityReferenceService,
            Clock clock) {
        this.householdRepository = householdRepository;
        this.membershipRepository = membershipRepository;
        this.identityReferenceService = identityReferenceService;
        this.clock = clock;
    }

    @Transactional
    public HouseholdResponse createHousehold(CreateHouseholdRequest request, Long actorAccountId) {
        String householdCode = request.householdCode().trim();

        requireExistingAccount(actorAccountId);
        requireExistingPerson(request.headPersonId());

        if (householdRepository.existsByCodeIgnoreCase(householdCode)) {
            throw new ResidencyConflictException("Household code already exists: " + householdCode);
        }

        if (membershipRepository.hasMembershipOverlappingOpenEndedPeriod(
                request.headPersonId(), request.validFrom())) {
            throw new ResidencyConflictException("Head person already belongs to a household for this period");
        }

        Instant recordedAt = clock.instant();
        Household household = householdRepository.save(
                Household.create(householdCode, actorAccountId, recordedAt));

        HouseholdMembership headMembership = membershipRepository.save(
                HouseholdMembership.createHead(
                        household,
                        request.headPersonId(),
                        request.validFrom(),
                        actorAccountId,
                        recordedAt));

        return new HouseholdResponse(
                household.getId(),
                household.getCode(),
                household.getStatus(),
                headMembership.getPersonId(),
                headMembership.getValidFrom(),
                household.getCreatedAt());
    }

    private void requireExistingPerson(Long personId) {
        if (!identityReferenceService.personExists(personId)) {
            throw new ResidencyReferenceNotFoundException("Person does not exist: " + personId);
        }
    }

    private void requireExistingAccount(Long accountId) {
        if (accountId == null || !identityReferenceService.accountExists(accountId)) {
            throw new ResidencyReferenceNotFoundException("Actor account does not exist: " + accountId);
        }
    }
}
