package com.project.bluemoon.residency.service;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.service.PersonService;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.response.HouseholdMembershipPageResponse;
import com.project.bluemoon.residency.dto.response.HouseholdMembershipResponse;
import com.project.bluemoon.residency.dto.response.HouseholdResponse;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.entity.MemberRole;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.security.SecurityUtils;
import com.project.bluemoon.security.UserPrincipal;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    @Transactional(readOnly = true)
    public HouseholdResponse get(long householdId) {
        requireManagerAccountId();
        Household household = findHousehold(householdId);
        HouseholdMembership head = memberships
                .findByHousehold_IdAndRoleAndValidToIsNull(householdId, MemberRole.HEAD)
                .orElse(null);
        return new HouseholdResponse(household.getId(), household.getCode(), household.getStatus(),
                head != null ? head.getId() : null,
                head != null ? head.getPersonId() : null,
                head != null ? head.getValidFrom() : null,
                household.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public HouseholdMembershipPageResponse listMemberships(long householdId, int page, int size) {
        requireManagerAccountId();
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("INVALID_PAGE", "Page hoặc size không hợp lệ");
        }
        findHousehold(householdId);
        Page<HouseholdMembership> result = memberships.findByHousehold_Id(
                householdId,
                PageRequest.of(page, size, Sort.by("validFrom").ascending().and(
                        Sort.by("id").ascending())));
        return new HouseholdMembershipPageResponse(
                result.getContent().stream()
                        .map(membership -> toMembershipResponse(membership, householdId))
                        .toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(),
                result.getTotalPages());
    }

    @Transactional
    public HouseholdMembershipResponse addMember(long householdId, AddHouseholdMemberRequest request) {
        long actorAccountId = requireManagerAccountId();
        Household household = findHousehold(householdId);
        if (household.getStatus() != HouseholdStatus.ACTIVE) {
            throw new ConflictException("HOUSEHOLD_CLOSED", "Hộ đã đóng");
        }
        persons.getPerson(request.personId());
        HouseholdMembership head = memberships
                .findByHousehold_IdAndRoleAndValidToIsNull(householdId, MemberRole.HEAD)
                .orElseThrow(() -> new ConflictException(
                        "HOUSEHOLD_HEAD_MISSING", "Hộ chưa có chủ hộ đang mở"));
        if (request.validFrom().isBefore(head.getValidFrom())) {
            throw new ConflictException("MEMBER_BEFORE_HEAD",
                    "Ngày bắt đầu của thành viên không được trước ngày bắt đầu của chủ hộ");
        }
        if (memberships.hasMembershipOverlappingOpenEndedPeriod(
                request.personId(), request.validFrom())) {
            throw new ConflictException("PERSON_MEMBERSHIP_OVERLAP",
                    "Người này đã thuộc một hộ trong khoảng hiệu lực");
        }

        try {
            HouseholdMembership member = memberships.saveAndFlush(HouseholdMembership.createMember(
                    household, request.personId(), request.validFrom(), actorAccountId,
                    clock.instant()));
            return toMembershipResponse(member, householdId);
        } catch (DataIntegrityViolationException ex) {
            // The generated unique key protects cross-household requests that passed the precheck.
            throw new ConflictException("HOUSEHOLD_CONSTRAINT", "Dữ liệu hộ xung đột với ràng buộc hiện có");
        }
    }

    private Household findHousehold(long householdId) {
        return households.findById(householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Hộ", "id", householdId));
    }

    private HouseholdMembershipResponse toMembershipResponse(
            HouseholdMembership membership, long householdId) {
        return new HouseholdMembershipResponse(
                membership.getId(), householdId, membership.getPersonId(),
                membership.getRole(), membership.getValidFrom(), membership.getValidTo(),
                membership.getRecordedAt());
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
