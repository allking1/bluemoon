package com.project.bluemoon.residency.service;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.service.PersonService;
import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.CloseHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.TransferHouseholdHeadRequest;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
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

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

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
                    head.getId(), head.getPersonId(), head.getValidFrom(), null,
                    household.getCreatedAt());
        } catch (DataIntegrityViolationException ex) {
            // Unique constraints also guard concurrent requests that passed the prechecks.
            throw new ConflictException("HOUSEHOLD_CONSTRAINT", "Dữ liệu hộ xung đột với ràng buộc hiện có");
        }
    }

    @Transactional(readOnly = true)
    public HouseholdResponse get(long householdId) {
        requireManagerAccountId();
        Household household = findHousehold(householdId);
        return toHouseholdResponse(household);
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
        Household household = findActiveHouseholdForUpdate(householdId);
        persons.getPerson(request.personId());
        HouseholdMembership head = memberships
                .findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(householdId, MemberRole.HEAD)
                .stream().findFirst()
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

    @Transactional
    public HouseholdMembershipResponse leaveMember(
            long householdId, long membershipId, LeaveHouseholdMemberRequest request) {
        long actorAccountId = requireManagerAccountId();
        findActiveHouseholdForUpdate(householdId);
        HouseholdMembership member = memberships.findByIdAndHousehold_Id(membershipId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Thành viên hộ", "id", membershipId));
        if (member.getRole() != MemberRole.MEMBER) {
            throw new ConflictException("MEMBERSHIP_NOT_MEMBER", "Cần đổi chủ hộ trước khi chủ hộ rời hộ");
        }
        if (member.getValidTo() != null) {
            throw new ConflictException("MEMBERSHIP_ALREADY_ENDED", "Membership đã kết thúc");
        }
        if (!request.validTo().isAfter(member.getValidFrom())) {
            throw new ConflictException("INVALID_MEMBERSHIP_END", "Ngày rời phải sau ngày bắt đầu");
        }
        member.end(request.validTo(), actorAccountId, clock.instant());
        memberships.flush();
        return toMembershipResponse(member, householdId);
    }

    @Transactional
    public HouseholdResponse transferHead(long householdId, TransferHouseholdHeadRequest request) {
        long actorAccountId = requireManagerAccountId();
        Household household = findActiveHouseholdForUpdate(householdId);
        HouseholdMembership oldHead = memberships
                .findByHousehold_IdAndRoleAndValidToIsNull(householdId, MemberRole.HEAD)
                .orElseThrow(() -> new ConflictException(
                        "HOUSEHOLD_HEAD_MISSING", "Hộ chưa có chủ hộ đang mở"));
        HouseholdMembership newHead = memberships
                .findByIdAndHousehold_Id(request.newHeadMembershipId(), householdId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Thành viên hộ", "id", request.newHeadMembershipId()));
        if (newHead.getRole() != MemberRole.MEMBER || newHead.getValidTo() != null) {
            throw new ConflictException("NEW_HEAD_NOT_MEMBER", "Chủ hộ mới phải là MEMBER đang mở");
        }
        LocalDate on = request.transferDate();
        if (!on.isAfter(oldHead.getValidFrom()) || !on.isAfter(newHead.getValidFrom())) {
            throw new ConflictException("INVALID_TRANSFER_DATE",
                    "Ngày đổi chủ hộ phải sau ngày bắt đầu của cả hai người");
        }
        Instant recordedAt = clock.instant();
        oldHead.end(on, actorAccountId, recordedAt);
        newHead.end(on, actorAccountId, recordedAt);
        memberships.flush();
        try {
            memberships.save(HouseholdMembership.createHead(
                    household, newHead.getPersonId(), on, actorAccountId, recordedAt));
            memberships.save(HouseholdMembership.createMember(
                    household, oldHead.getPersonId(), on, actorAccountId, recordedAt));
            memberships.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("HOUSEHOLD_CONSTRAINT", "Dữ liệu hộ xung đột với ràng buộc hiện có");
        }
        return toHouseholdResponse(household);
    }

    @Transactional
    public HouseholdResponse close(long householdId, CloseHouseholdRequest request) {
        long actorAccountId = requireManagerAccountId();
        Household household = findActiveHouseholdForUpdate(householdId);
        LocalDate on = request.closedOn();
        if (on.isAfter(LocalDate.now(clock.withZone(BUSINESS_ZONE)))) {
            throw new ConflictException("INVALID_CLOSE_DATE", "Không thể đóng hộ vào tương lai");
        }
        List<HouseholdMembership> history =
                memberships.findByHousehold_IdOrderByValidFromAscIdAsc(householdId);
        if (history.stream().anyMatch(m -> !on.isAfter(m.getValidFrom())
                || (m.getValidTo() != null && m.getValidTo().isAfter(on)))) {
            throw new ConflictException("CLOSE_CONFLICTS_HISTORY",
                    "Ngày đóng hộ xung đột với lịch sử thành viên");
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
                .orElseThrow(() -> new ResourceNotFoundException("Hộ", "id", householdId));
        if (household.getStatus() != HouseholdStatus.ACTIVE) {
            throw new ConflictException("HOUSEHOLD_CLOSED", "Hộ đã đóng");
        }
        return household;
    }

    private Household findHousehold(long householdId) {
        return households.findById(householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Hộ", "id", householdId));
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
