package com.project.bluemoon.residency.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.residency.api.HouseholdEligibility;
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
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import com.project.bluemoon.shared.time.TimeConstants;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HouseholdService {

    private static final Logger log = LoggerFactory.getLogger(HouseholdService.class);
    private static final String MEMBERSHIP_ACTIVE_PERSON_CONSTRAINT = "uq_membership_active_person";

    private final HouseholdRepository households;
    private final HouseholdMembershipRepository memberships;
    private final HouseholdChangeRepository changes;
    private final HouseholdOccupancyRepository occupancies;
    private final ResidencyLockCoordinator lockCoordinator;
    private final ResidencyDeadlockRetryExecutor writeExecutor;
    private final PersonDirectory persons;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    public HouseholdService(HouseholdRepository households,
                            HouseholdMembershipRepository memberships,
                            HouseholdChangeRepository changes,
                            HouseholdOccupancyRepository occupancies,
                            ResidencyLockCoordinator lockCoordinator,
                            ResidencyDeadlockRetryExecutor writeExecutor,
                            PersonDirectory persons,
                            CurrentAccount currentAccount,
                            Clock clock) {
        this.households = households;
        this.memberships = memberships;
        this.changes = changes;
        this.occupancies = occupancies;
        this.lockCoordinator = lockCoordinator;
        this.writeExecutor = writeExecutor;
        this.persons = persons;
        this.currentAccount = currentAccount;
        this.clock = clock;
    }

    public HouseholdResponse create(CreateHouseholdRequest request) {
        return writeExecutor.executeReadCommitted(() -> createInTx(request));
    }

    private HouseholdResponse createInTx(CreateHouseholdRequest request) {
        long actorAccountId = currentAccount.requireActiveManager();
        String code = request.householdCode().trim();

        // Identity owns Person; Residency only checks the public API contract.
        persons.requireExists(request.headPersonId());
        lockCoordinator.lockPerson(request.headPersonId());

        if (households.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("HOUSEHOLD_CODE_EXISTS", "Household code already exists");
        }
        if (!memberships.findOverlappingOpenEndedPeriodIds(
                request.headPersonId(), request.validFrom()).isEmpty()) {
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
        currentAccount.requireActiveManagerOrAccountant();
        Household household = findHousehold(householdId);
        return toHouseholdResponse(household);
    }

    /**
     * Cross-module read contract for household eligibility on {@code effectiveOn} without HTTP
     * role checks or database row locking.
     */
    @Transactional(readOnly = true)
    public HouseholdEligibility findEligibilityOn(long householdId, LocalDate effectiveOn) {
        validateEffectiveOn(effectiveOn);
        Household household = findHousehold(householdId);
        return evaluateEligibility(household, effectiveOn);
    }

    /**
     * Cross-module read contract for household eligibility on {@code effectiveOn} that requires an
     * active enclosing transaction ({@code Propagation.MANDATORY}) to hold a shared row lock
     * ({@code FOR SHARE}) on the household record until the caller commits.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public HouseholdEligibility findEligibilityOnForShare(long householdId, LocalDate effectiveOn) {
        validateEffectiveOn(effectiveOn);
        Household household = households.findByIdForShare(householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household not found"));
        return evaluateEligibility(household, effectiveOn);
    }

    private static void validateEffectiveOn(LocalDate effectiveOn) {
        if (effectiveOn == null) {
            throw new BusinessException("INVALID_EFFECTIVE_DATE", "Effective date is required");
        }
    }

    private HouseholdEligibility evaluateEligibility(Household household, LocalDate effectiveOn) {
        long householdId = household.getId();
        LocalDate startedOn = memberships
                .findEarliestValidFromByHouseholdIdAndRole(householdId, MemberRole.HEAD)
                .orElse(null);
        LocalDate closedOn = household.getClosedOn();
        boolean eligible = startedOn != null
                && !effectiveOn.isBefore(startedOn)
                && (closedOn == null || effectiveOn.isBefore(closedOn));
        return new HouseholdEligibility(
                householdId,
                household.getCode(),
                toPublicStatus(household.getStatus()),
                startedOn,
                closedOn,
                effectiveOn,
                eligible);
    }

    @Transactional(readOnly = true)
    public PageResponse<HouseholdResponse> search(
            String householdCode, HouseholdStatus status, int page, int size) {
        currentAccount.requireActiveManagerOrAccountant();
        validatePageBounds(page, size);
        String codePattern = toContainsLikePattern(normalizeNullableText(householdCode));
        Page<Household> result = households.search(
                codePattern,
                status,
                PageRequest.of(page, size, Sort.by("id").ascending()));
        List<Long> activeIds = result.getContent().stream()
                .filter(h -> h.getStatus() == HouseholdStatus.ACTIVE)
                .map(Household::getId)
                .toList();
        Map<Long, List<HouseholdMembership>> headsByHouseholdId = activeIds.isEmpty()
                ? Map.of()
                : memberships.findByHouseholdIdsAndRoleOrdered(activeIds, MemberRole.HEAD).stream()
                        .collect(Collectors.groupingBy(m -> m.getHousehold().getId()));
        LocalDate today = LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));
        return PageResponse.from(result, household -> {
            HouseholdMembership head = household.getStatus() == HouseholdStatus.ACTIVE
                    ? pickDisplayHead(headsByHouseholdId.getOrDefault(household.getId(), List.of()), today)
                    : null;
            return toHouseholdResponse(household, head);
        });
    }

    @Transactional(readOnly = true)
    public PageResponse<HouseholdMembershipResponse> listMemberships(long householdId, int page, int size) {
        currentAccount.requireActiveManagerOrAccountant();
        validatePageBounds(page, size);
        findHousehold(householdId);
        Page<HouseholdMembership> result = memberships.findByHousehold_Id(
                householdId,
                PageRequest.of(page, size, Sort.by("validFrom").ascending().and(
                        Sort.by("id").ascending())));
        return PageResponse.from(result, membership -> toMembershipResponse(membership, householdId));
    }

    @Transactional(readOnly = true)
    public PageResponse<HouseholdChangeResponse> listChanges(long householdId, int page, int size) {
        currentAccount.requireActiveManagerOrAccountant();
        validatePageBounds(page, size);
        findHousehold(householdId);
        Page<HouseholdChange> result = changes.findByHousehold_Id(
                householdId, PageRequest.of(page, size,
                        Sort.by("recordedAt").ascending().and(Sort.by("id").ascending())));
        return PageResponse.from(result, this::toChangeResponse);
    }

    public HouseholdMembershipResponse addMember(long householdId, AddHouseholdMemberRequest request) {
        return writeExecutor.executeReadCommitted(() -> addMemberInTx(householdId, request));
    }

    private HouseholdMembershipResponse addMemberInTx(long householdId, AddHouseholdMemberRequest request) {
        long actorAccountId = currentAccount.requireActiveManager();
        Household household = findActiveHouseholdForUpdate(householdId);
        persons.requireExists(request.personId());
        lockCoordinator.lockPerson(request.personId());
        HouseholdMembership head = memberships
                .findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(householdId, MemberRole.HEAD)
                .stream().findFirst()
                .orElseThrow(() -> new ConflictException(
                        "HOUSEHOLD_HEAD_MISSING", "Household has no open head membership"));
        if (request.validFrom().isBefore(head.getValidFrom())) {
            throw new ConflictException("MEMBER_BEFORE_HEAD",
                    "Member start date cannot be before the first head start date");
        }
        if (!memberships.findOverlappingOpenEndedPeriodIds(
                request.personId(), request.validFrom()).isEmpty()) {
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

    public HouseholdMembershipResponse leaveMember(
            long householdId, long membershipId, LeaveHouseholdMemberRequest request) {
        return writeExecutor.executeReadCommitted(
                () -> leaveMemberInTx(householdId, membershipId, request));
    }

    private HouseholdMembershipResponse leaveMemberInTx(
            long householdId, long membershipId, LeaveHouseholdMemberRequest request) {
        long actorAccountId = currentAccount.requireActiveManager();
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

    public HouseholdChangeResponse cancelLeave(long householdId, long membershipId) {
        return writeExecutor.executeReadCommitted(() -> cancelLeaveInTx(householdId, membershipId));
    }

    private HouseholdChangeResponse cancelLeaveInTx(long householdId, long membershipId) {
        long actorAccountId = currentAccount.requireActiveManager();
        findActiveHouseholdForUpdate(householdId);
        HouseholdMembership snapshotMember = memberships.findByIdAndHousehold_Id(membershipId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household membership not found"));
        if (snapshotMember.getRole() != MemberRole.MEMBER || snapshotMember.getValidTo() == null) {
            throw new ConflictException("CANCELLATION_NOT_SCHEDULED", "No scheduled leave found to cancel");
        }
        requireFutureCancellationDate(snapshotMember.getValidTo());
        HouseholdChange change = changes
                .findByHousehold_IdAndTypeAndSourceMembershipIdAndCancelledAtIsNull(
                        householdId, HouseholdChangeType.LEAVE, membershipId)
                .orElseThrow(() -> new ConflictException(
                        "CANCELLATION_NOT_SCHEDULED", "No scheduled leave found to cancel"));
        if (!change.getEffectiveOn().equals(snapshotMember.getValidTo())) {
            throw new ConflictException(
                    "CANCELLATION_NOT_SCHEDULED", "Scheduled leave does not match current membership state");
        }
        // Acquire Person lock before locking the membership row to keep HOUSEHOLD -> PERSON -> MEMBERSHIP order.
        lockCoordinator.lockPerson(snapshotMember.getPersonId());
        HouseholdMembership member = memberships.findByIdAndHouseholdIdForUpdate(membershipId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Household membership not found"));
        if (!memberships.findOtherOverlappingOpenEndedPeriodIds(
                member.getPersonId(), member.getId(), member.getValidFrom()).isEmpty()) {
            throw new ConflictException("CANCELLATION_CONFLICTS_MEMBERSHIP",
                    "Person already has another membership overlapping the restored period");
        }
        member.reopen();
        change.cancel(actorAccountId, clock.instant());
        try {
            memberships.flush();
            changes.flush();
        } catch (DataIntegrityViolationException ex) {
            if (ResidencyConstraintMatcher.isUniqueConstraintViolation(
                    ex, MEMBERSHIP_ACTIVE_PERSON_CONSTRAINT)) {
                throw new ConflictException("CANCELLATION_CONFLICTS_MEMBERSHIP",
                        "Person already has another membership overlapping the restored period");
            }
            log.warn("Failed to cancel leave for household {} membership {} due to integrity constraint",
                    householdId, membershipId, ex);
            throw ex;
        }
        return toChangeResponse(change);
    }

    @Transactional
    public HouseholdChangeResponse transferHead(long householdId, TransferHouseholdHeadRequest request) {
        long actorAccountId = currentAccount.requireActiveManager();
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
        return toChangeResponse(change);
    }

    @Transactional
    public HouseholdChangeResponse cancelHeadTransfer(long householdId, long changeId) {
        long actorAccountId = currentAccount.requireActiveManager();
        findActiveHouseholdForUpdate(householdId);
        HouseholdChange change = changes.findByIdAndHousehold_Id(changeId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Scheduled head transfer not found"));
        if (change.getType() != HouseholdChangeType.HEAD_TRANSFER || change.getCancelledAt() != null) {
            throw new ConflictException("CANCELLATION_NOT_SCHEDULED", "No scheduled head transfer found to cancel");
        }
        requireFutureCancellationDate(change.getEffectiveOn());
        List<HouseholdMembership> created = memberships.findByOriginChangeId(change.getId());
        HouseholdMembership promoted = created.stream()
                .filter(m -> m.getRole() == MemberRole.HEAD).findFirst()
                .orElseThrow(() -> new ConflictException(
                        "CANCELLATION_NOT_SCHEDULED", "Scheduled promoted head role is missing"));
        HouseholdMembership demoted = created.stream()
                .filter(m -> m.getRole() == MemberRole.MEMBER).findFirst()
                .orElseThrow(() -> new ConflictException(
                        "CANCELLATION_NOT_SCHEDULED", "Scheduled demoted member role is missing"));
        if (created.size() != 2 || !change.getEffectiveOn().equals(promoted.getValidFrom())
                || !change.getEffectiveOn().equals(demoted.getValidFrom())) {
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
        if (!on.isAfter(LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE)))) {
            throw new ConflictException("CANCELLATION_ALREADY_EFFECTIVE",
                    "Only scheduled changes with a future effective date can be cancelled");
        }
    }

    public HouseholdResponse close(long householdId, CloseHouseholdRequest request) {
        return writeExecutor.executeReadCommitted(() -> closeInTx(householdId, request));
    }

    private HouseholdResponse closeInTx(long householdId, CloseHouseholdRequest request) {
        long actorAccountId = currentAccount.requireActiveManager();
        Household household = findActiveHouseholdForUpdate(householdId);
        LocalDate on = request.closedOn();
        if (on.isAfter(LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE)))) {
            throw new ConflictException("INVALID_CLOSE_DATE", "Household close date cannot be in the future");
        }
        if (households.hasParkingCardsBlockingClosure(householdId, ParkingCardService.OPEN_STATUSES, on)) {
            throw new ConflictException("HOUSEHOLD_HAS_OPEN_PARKING_CARDS",
                    "Resolve pending requests and end all parking card periods by the household closure date");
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
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("INVALID_PAGE", "Page or size is invalid");
        }
    }

    private static String normalizeNullableText(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String toContainsLikePattern(String value) {
        if (value == null) {
            return null;
        }
        String escaped = value.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private HouseholdResponse toHouseholdResponse(Household household) {
        HouseholdMembership head = null;
        if (household.getStatus() == HouseholdStatus.ACTIVE) {
            LocalDate today = LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));
            List<HouseholdMembership> heads = memberships
                    .findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(household.getId(), MemberRole.HEAD);
            head = pickDisplayHead(heads, today);
        }
        return toHouseholdResponse(household, head);
    }

    private static HouseholdMembership pickDisplayHead(
            List<HouseholdMembership> heads, LocalDate today) {
        return heads.stream()
                .filter(m -> !m.getValidFrom().isAfter(today)
                        && (m.getValidTo() == null || m.getValidTo().isAfter(today)))
                .findFirst()
                .orElseGet(() -> heads.stream()
                        .filter(m -> m.getValidFrom().isAfter(today))
                        .findFirst()
                        .orElse(null));
    }

    private HouseholdResponse toHouseholdResponse(Household household, HouseholdMembership head) {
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

    private static com.project.bluemoon.residency.api.HouseholdStatus toPublicStatus(
            HouseholdStatus status) {
        return switch (status) {
            case ACTIVE -> com.project.bluemoon.residency.api.HouseholdStatus.ACTIVE;
            case CLOSED -> com.project.bluemoon.residency.api.HouseholdStatus.CLOSED;
        };
    }
}
