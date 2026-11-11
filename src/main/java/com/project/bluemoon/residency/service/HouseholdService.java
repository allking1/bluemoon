package com.project.bluemoon.residency.service;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.service.PersonService;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.response.HouseholdResponse;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.security.SecurityUtils;
import com.project.bluemoon.security.UserPrincipal;
import com.project.bluemoon.shared.exception.ConflictException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Service
public class HouseholdService {

    private final HouseholdRepository households;
    private final HouseholdMembershipRepository memberships;
    private final PersonService persons;
    private final Clock clock;

    public HouseholdService(HouseholdRepository households,
                            HouseholdMembershipRepository memberships,
                            PersonService persons,
                            Clock clock) {
        this.households = households;
        this.memberships = memberships;
        this.persons = persons;
        this.clock = clock;
    }

    @Transactional
    public HouseholdResponse create(CreateHouseholdRequest request) {
        long actorAccountId = requireManagerAccountId();
        String code = request.householdCode().trim();

        // Identity owns Person; Residency only checks the public service contract.
        persons.getPerson(request.headPersonId());

        if (households.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("HOUSEHOLD_CODE_EXISTS", "Mã hộ đã tồn tại");
        }
        if (memberships.hasMembershipOverlappingOpenEndedPeriod(request.headPersonId(), request.validFrom())) {
            throw new ConflictException("PERSON_MEMBERSHIP_OVERLAP", "Người này đã thuộc một hộ trong khoảng hiệu lực");
        }

        Instant recordedAt = clock.instant();
        try {
            Household household = households.saveAndFlush(Household.create(code, actorAccountId, recordedAt));
            HouseholdMembership head = memberships.saveAndFlush(HouseholdMembership.createHead(
                    household, request.headPersonId(), request.validFrom(), actorAccountId, recordedAt));
            return new HouseholdResponse(household.getId(), household.getCode(), household.getStatus(),
                    head.getId(), head.getPersonId(), head.getValidFrom(), household.getCreatedAt());
        } catch (DataIntegrityViolationException ex) {
            // Unique constraints also guard concurrent requests that passed the prechecks.
            throw new ConflictException("HOUSEHOLD_CONSTRAINT", "Dữ liệu hộ xung đột với ràng buộc hiện có");
        }
    }

    private long requireManagerAccountId() {
        UserPrincipal principal = SecurityUtils.getCurrentPrincipal().orElseThrow(
                () -> new AuthenticationCredentialsNotFoundException("Authentication required"));
        boolean manager = principal.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_MANAGER".equals(authority.getAuthority()));
        if (principal.getStatus() != AccountStatus.ACTIVE || !manager
                || principal.getId() == null || principal.getId() <= 0) {
            throw new AccessDeniedException("Active MANAGER account required");
        }
        return principal.getId();
    }
}
