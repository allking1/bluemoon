package com.project.bluemoon.residency.service;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.service.PersonService;
import com.project.bluemoon.property.dto.response.PageResponse;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CloseHouseholdRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.TransferHouseholdHeadRequest;
import com.project.bluemoon.residency.dto.response.HouseholdChangeResponse;
import com.project.bluemoon.residency.dto.response.HouseholdMembershipResponse;
import com.project.bluemoon.residency.dto.response.HouseholdResponse;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdChange;
import com.project.bluemoon.residency.entity.HouseholdChangeType;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.entity.MemberRole;
import com.project.bluemoon.residency.repository.HouseholdChangeRepository;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import com.project.bluemoon.security.SecurityUtils;
import com.project.bluemoon.security.UserPrincipal;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HouseholdService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Set<String> MANAGER_AUTHORITIES = Set.of("ROLE_MANAGER");
    private static final Set<String> VIEWER_AUTHORITIES = Set.of("ROLE_MANAGER", "ROLE_ACCOUNTANT");

    private final HouseholdRepository households;
    private final HouseholdMembershipRepository memberships;
    private final HouseholdChangeRepository changes;
    private final HouseholdOccupancyRepository occupancies;
    private final PersonService persons;
    private final Clock clock;

    public HouseholdService(HouseholdRepository households,
                            HouseholdMembershipRepository memberships,
                            HouseholdChangeRepository changes,
                            HouseholdOccupancyRepository occupancies,
                            PersonService persons,
                            Clock clock) {
        this.households = households;
        this.memberships = memberships;
        this.changes = changes;
        this.occupancies = occupancies;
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
            throw new ConflictException("HOUSEHOLD_CODE_EXISTS", "Household code already exists");
        }
        if (memberships.hasMembershipOverlappingOpenEndedPeriod(request.headPersonId(), request.validFrom())) {
            throw new ConflictException(
                    "PERSON_MEMBERSHIP_OVERLAP",
                    "Person already belongs to a household in an overlapping period");
        }

        Instant recordedAt = clock.instant();
        try {
            Household household = households.saveAndFlush(Household.create(code, actorAccountId, recordedAt));
            HouseholdMembership head = memberships.saveAndFlush(HouseholdMembership.createHead(
                    household, request.headPersonId(), request.validFrom(), actorAccountId, recordedAt));
            return new HouseholdResponse(household.getId(), household.getCode(), household.getStatus(),
                    head.getId(), head.getPersonId(), head.getValidFrom(), null,
                    household.getCreatedAt());
        } catch (DataIntegrityViolationException ex) {
            // Unique constraints also guard concurrent requests that passed the prechecks.
            throw new ConflictException("HOUSEHOLD_CONSTRAINT", "Household data conflicts with existing constraints");
        }
    }

    @Transactional(readOnly = true)
    public HouseholdResponse get(long householdId) {
        requireViewerAccountId();
        Household household = findHousehold(householdId);
        return toHouseholdResponse(household);
    }

    @Transactional(readOnly = true)
    public PageResponse<HouseholdResponse> search(
            String householdCode, HouseholdStatus status, int page, int size) {
        requireViewerAccountId();
        validatePageBounds(page, size);
        String normalizedCode = normalizeNullableText(householdCode);
        Page<Household> result = households.search(
                normalizedCode,
                status,
                PageRequest.of(page, size, Sort.by("id").ascending()));
        return new PageResponse<>(
                result.getContent().stream().map(this::toHouseholdResponse).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public PageResponse<HouseholdMembershipResponse> listMemberships(long householdId, int page, int size) {
        requireViewerAccountId();
        validatePageBounds(page, size);
        findHousehold(householdId);
        Page<HouseholdMembership> result = memberships.findByHousehold_Id(
                householdId,
                PageRequest.of(page, size, Sort.by("validFrom").ascending().and(
                        Sort.by("id").ascending())));
        return new PageResponse<>(
                result.getContent().stream()
                        .map(membership -> toMembershipResponse(membership, householdId))
                        .toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(),
                result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public PageResponse<HouseholdChangeResponse> listChanges(long householdId, int page, int size) {
        requireViewerAccountId();
        validatePageBounds(page, size);
        findHousehold(householdId);
        Page<HouseholdChange> result = changes.findByHousehold_Id(
                householdId, PageRequest.of(page, size,
                        Sort.by("recordedAt").ascending().and(Sort.by("id").ascending())));
        return new PageResponse<>(
                result.getContent().stream().map(this::toChangeResponse).toList(),
                result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public HouseholdMembershipResponse addMember(long householdId, AddHouseholdMemberRequest request) {
        long actorAccountId = requireManagerAccountId();
        Household household = findActiveHouseholdForUpdate(householdId);
        persons.getPerson(request.personId());
        HouseholdMembership head = memberships
                .findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(householdId, MemberRole.HEAD)
                .stream().findFirst()
                .orElseThrow(() -> new ConflictException(
                        "HOUSEHOLD_HEAD_MISSING", "Household has no open head membership"));
        if (request.validFrom().isBefore(head.getValidFrom())) {
            throw new ConflictException("MEMBER_BEFORE_HEAD",
                    "Member start date cannot be before the first head start date");
        }
        if (memberships.hasMembershipOverlappingOpenEndedPeriod(
                request.personId(), request.validFrom())) {
            throw new ConflictException("PERSON_MEMBERSHIP_OVERLAP",
                    "Person already belongs to a household in an overlapping period");
        }

        String relationshipToHead = normalizeNullableText(request.relationshipToHead());
        try {
            HouseholdMembership member = memberships.saveAndFlush(HouseholdMembership.createMember(
                    household, request.personId(), relationshipToHead, request.validFrom(),
                    actorAccountId, clock.instant()));
            return toMembershipResponse(member, householdId);
        } catch (DataIntegrityViolationException ex) {
            // The generated unique key protects cross-household requests that passed the precheck.
            throw new ConflictException("HOUSEHOLD_CONSTRAINT", "Household data conflicts with existing constraints");
        }
    }

    @Transactional
    public HouseholdMembershipResponse leaveMember(
            long householdId, long membershipId, LeaveHouseholdMemberRequest request) {
        long actorAccountId = requireManagerAccountId();
        Household household = findActiveHouseholdForUpdate(householdId);
        HouseholdMembership member = memberships.findByIdAndHouseholdIdForUpdate(membershipId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household membership not found"));
        if (member.getRole() != MemberRole.MEMBER) {
            throw new ConflictException("MEMBERSHIP_NOT_MEMBER", "Head must be transferred before leaving household");
        }
        if (member.getValidTo() != null) {
            throw new ConflictException("MEMBERSHIP_ALREADY_ENDED", "Membership has already ended");
        }
        if (!request.validTo().isAfter(member.getValidFrom())) {
            throw new ConflictException("INVALID_MEMBERSHIP_END", "Leave date must be after membership start date");
        }
        Instant recordedAt = clock.instant();
        changes.save(HouseholdChange.leave(
                household, member, request.validTo(), actorAccountId, recordedAt));
        member.end(request.validTo(), actorAccountId, recordedAt);
        memberships.flush();
        return toMembershipResponse(member, householdId);
    }

    @Transactional
    public HouseholdChangeResponse cancelLeave(long householdId, long membershipId) {
        long actorAccountId = requireManagerAccountId();
        findActiveHouseholdForUpdate(householdId);
        HouseholdMembership member = memberships.findByIdAndHouseholdIdForUpdate(membershipId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household membership not found"));
        if (member.getRole() != MemberRole.MEMBER || member.getValidTo() == null) {
            throw new ConflictException("CANCELLATION_NOT_SCHEDULED", "No scheduled leave found to cancel");
        }
        requireFutureCancellationDate(member.getValidTo());
        HouseholdChange change = changes
                .findByHousehold_IdAndTypeAndSourceMembershipIdAndCancelledAtIsNull(
                        householdId, HouseholdChangeType.LEAVE, membershipId)
                .orElseThrow(() -> new ConflictException(
                        "CANCELLATION_NOT_SCHEDULED", "No scheduled leave found to cancel"));
        if (!change.getEffectiveOn().equals(member.getValidTo())) {
            throw new ConflictException(
                    "CANCELLATION_NOT_SCHEDULED", "Scheduled leave does not match current membership state");
        }
        if (memberships.hasOtherMembershipOverlappingOpenEndedPeriod(
                member.getPersonId(), member.getId(), member.getValidFrom())) {
            throw new ConflictException("CANCELLATION_CONFLICTS_MEMBERSHIP",
                    "Person already has another membership overlapping the restored period");
        }
        member.reopen();
        change.cancel(actorAccountId, clock.instant());
        try {
            memberships.flush();
            changes.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("CANCELLATION_CONFLICTS_MEMBERSHIP",
                    "Person already has another membership overlapping the restored period");
        }
        return toChangeResponse(change);
    }

    @Transactional
    public HouseholdResponse transferHead(long householdId, TransferHouseholdHeadRequest request) {
        long actorAccountId = requireManagerAccountId();
        Household household = findActiveHouseholdForUpdate(householdId);
        HouseholdMembership oldHead = memberships
                .findByHousehold_IdAndRoleAndValidToIsNull(householdId, MemberRole.HEAD)
                .orElseThrow(() -> new ConflictException(
                        "HOUSEHOLD_HEAD_MISSING", "Household has no open head membership"));
        HouseholdMembership newHead = memberships
                .findByIdAndHousehold_Id(request.newHeadMembershipId(), householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household membership not found"));
        if (newHead.getRole() != MemberRole.MEMBER || newHead.getValidTo() != null) {
            throw new ConflictException("NEW_HEAD_NOT_MEMBER", "New head must be an active MEMBER");
        }
        LocalDate on = request.transferDate();
        if (!on.isAfter(oldHead.getValidFrom()) || !on.isAfter(newHead.getValidFrom())) {
            throw new ConflictException("INVALID_TRANSFER_DATE",
                    "Transfer date must be after start dates of both memberships");
        }
        Instant recordedAt = clock.instant();
        HouseholdChange change = changes.saveAndFlush(HouseholdChange.transfer(
                household, oldHead, newHead, on, actorAccountId, recordedAt));
        oldHead.end(on, actorAccountId, recordedAt);
        newHead.end(on, actorAccountId, recordedAt);
        memberships.flush();
        try {
            HouseholdMembership promoted = HouseholdMembership.createHead(
                    household, newHead.getPersonId(), on, actorAccountId, recordedAt);
            HouseholdMembership demoted = HouseholdMembership.createMember(
                    household, oldHead.getPersonId(), on, actorAccountId, recordedAt);
            promoted.setOriginChangeId(change.getId());
            demoted.setOriginChangeId(change.getId());
            memberships.save(promoted);
            memberships.save(demoted);
            memberships.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("HOUSEHOLD_CONSTRAINT", "Household data conflicts with existing constraints");
        }
        return toHouseholdResponse(household);
    }

    @Transactional
    public HouseholdChangeResponse cancelHeadTransfer(long householdId, long newHeadMembershipId) {
        long actorAccountId = requireManagerAccountId();
        findActiveHouseholdForUpdate(householdId);
        HouseholdMembership promoted = memberships
                .findByIdAndHousehold_Id(newHeadMembershipId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Scheduled head membership not found"));
        if (promoted.getRole() != MemberRole.HEAD || promoted.getOriginChangeId() == null) {
            throw new ConflictException("CANCELLATION_NOT_SCHEDULED", "No scheduled head transfer found to cancel");
        }
        requireFutureCancellationDate(promoted.getValidFrom());
        HouseholdChange change = changes.findById(promoted.getOriginChangeId()).orElseThrow(() ->
                new ConflictException("CANCELLATION_NOT_SCHEDULED", "Scheduled head transfer not found"));
        if (change.getType() != HouseholdChangeType.HEAD_TRANSFER
                || !change.getHousehold().getId().equals(householdId)
                || !change.getEffectiveOn().equals(promoted.getValidFrom())
                || change.getCancelledAt() != null) {
            throw new ConflictException("CANCELLATION_NOT_SCHEDULED", "Scheduled head transfer is invalid");
        }
        List<HouseholdMembership> created = memberships.findByOriginChangeId(change.getId());
        HouseholdMembership demoted = created.stream()
                .filter(m -> m.getRole() == MemberRole.MEMBER).findFirst()
                .orElseThrow(() -> new ConflictException(
                        "CANCELLATION_NOT_SCHEDULED", "Scheduled demoted member role is missing"));
        if (created.size() != 2 || created.stream().noneMatch(m -> m.getId().equals(promoted.getId()))) {
            throw new ConflictException("CANCELLATION_NOT_SCHEDULED", "Scheduled head transfer records are incomplete");
        }
        if (promoted.getValidTo() != null || demoted.getValidTo() != null) {
            throw new ConflictException("CANCELLATION_DEPENDENCY",
                    "Dependent changes after this head transfer must be cancelled first");
        }
        HouseholdMembership oldHead = memberships.findByIdAndHousehold_Id(
                change.getSourceMembershipId(), householdId).orElseThrow(() ->
                new ConflictException("CANCELLATION_DEPENDENCY", "Original head membership is missing"));
        HouseholdMembership oldMember = memberships.findByIdAndHousehold_Id(
                change.getTargetMembershipId(), householdId).orElseThrow(() ->
                new ConflictException("CANCELLATION_DEPENDENCY", "Original member membership is missing"));
        if (!change.getEffectiveOn().equals(oldHead.getValidTo())
                || !change.getEffectiveOn().equals(oldMember.getValidTo())) {
            throw new ConflictException("CANCELLATION_DEPENDENCY",
                    "Original membership history has changed since this transfer");
        }
        memberships.deleteAll(created);
        memberships.flush();
        oldHead.reopen();
        oldMember.reopen();
        change.cancel(actorAccountId, clock.instant());
        memberships.flush();
        changes.flush();
        return toChangeResponse(change);
    }

    private void requireFutureCancellationDate(LocalDate on) {
        if (!on.isAfter(LocalDate.now(clock.withZone(BUSINESS_ZONE)))) {
            throw new ConflictException("CANCELLATION_ALREADY_EFFECTIVE",
                    "Only scheduled changes with a future effective date can be cancelled");
        }
    }

    @Transactional
    public HouseholdResponse close(long householdId, CloseHouseholdRequest request) {
        long actorAccountId = requireManagerAccountId();
        Household household = findActiveHouseholdForUpdate(householdId);
        LocalDate on = request.closedOn();
        if (on.isAfter(LocalDate.now(clock.withZone(BUSINESS_ZONE)))) {
            throw new ConflictException("INVALID_CLOSE_DATE", "Household close date cannot be in the future");
        }
        List<HouseholdMembership> history =
                memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId);
        if (history.stream().anyMatch(m -> !on.isAfter(m.getValidFrom())
                || (m.getValidTo() != null && m.getValidTo().isAfter(on)))) {
            throw new ConflictException("CLOSE_CONFLICTS_HISTORY",
                    "Close date conflicts with existing membership history");
        }
        if (occupancies.hasOccupancyAfter(householdId, on)) {
            throw new ConflictException("HOUSEHOLD_STILL_OCCUPIED",
                    "Household must leave its unit before closing");
        }
        Instant recordedAt = clock.instant();
        for (HouseholdMembership membership : history) {
            if (membership.getValidTo() == null) {
                membership.end(on, actorAccountId, recordedAt);
            }
        }
        household.close(on, actorAccountId, recordedAt);
        memberships.flush();
        households.flush();
        return toHouseholdResponse(household);
    }

    private Household findActiveHouseholdForUpdate(long householdId) {
        Household household = households.findByIdForUpdate(householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household not found"));
        if (household.getStatus() != HouseholdStatus.ACTIVE) {
            throw new ConflictException("HOUSEHOLD_CLOSED", "Household is already closed");
        }
        return household;
    }

    private Household findHousehold(long householdId) {
        return households.findById(householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household not found"));
    }

    private void validatePageBounds(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("INVALID_PAGE", "Page or size is invalid");
        }
    }

    private static String normalizeNullableText(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private HouseholdResponse toHouseholdResponse(Household household) {
        HouseholdMembership head = null;
        if (household.getStatus() == HouseholdStatus.ACTIVE) {
            LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
            List<HouseholdMembership> heads = memberships
                    .findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(household.getId(), MemberRole.HEAD);
            head = heads.stream()
                    .filter(m -> !m.getValidFrom().isAfter(today)
                            && (m.getValidTo() == null || m.getValidTo().isAfter(today)))
                    .findFirst()
                    .orElseGet(() -> heads.stream().filter(m -> m.getValidFrom().isAfter(today))
                            .findFirst().orElse(null));
        }
        return new HouseholdResponse(household.getId(), household.getCode(), household.getStatus(),
                head != null ? head.getId() : null,
                head != null ? head.getPersonId() : null,
                head != null ? head.getValidFrom() : null,
                household.getClosedOn(),
                household.getCreatedAt());
    }

    private HouseholdMembershipResponse toMembershipResponse(
            HouseholdMembership membership, long householdId) {
        return new HouseholdMembershipResponse(
                membership.getId(), householdId, membership.getPersonId(),
                membership.getRole(), membership.getRelationshipToHead(),
                membership.getValidFrom(), membership.getValidTo(),
                membership.getRecordedAt());
    }

    private HouseholdChangeResponse toChangeResponse(HouseholdChange change) {
        return new HouseholdChangeResponse(change.getId(), change.getHousehold().getId(),
                change.getType(), change.getEffectiveOn(), change.getSourceMembershipId(),
                change.getTargetMembershipId(), change.getSourcePersonId(),
                change.getTargetPersonId(), change.getRecordedByAccountId(),
                change.getRecordedAt(), change.getCancelledByAccountId(), change.getCancelledAt());
    }

    private long requireManagerAccountId() {
        return requireActiveAccountWithAnyAuthority(
                MANAGER_AUTHORITIES, "Active MANAGER account required");
    }

    private long requireViewerAccountId() {
        return requireActiveAccountWithAnyAuthority(
                VIEWER_AUTHORITIES, "Active MANAGER or ACCOUNTANT account required");
    }

    private long requireActiveAccountWithAnyAuthority(
            Set<String> allowedAuthorities, String deniedMessage) {
        UserPrincipal principal = SecurityUtils.getCurrentPrincipal().orElseThrow(
                () -> new AuthenticationCredentialsNotFoundException("Authentication required"));
        boolean matchedRole = principal.getAuthorities().stream()
                .anyMatch(authority -> allowedAuthorities.contains(authority.getAuthority()));
        if (principal.getStatus() != AccountStatus.ACTIVE || !matchedRole
                || principal.getId() == null || principal.getId() <= 0) {
            throw new AccessDeniedException(deniedMessage);
        }
        return principal.getId();
    }
}
