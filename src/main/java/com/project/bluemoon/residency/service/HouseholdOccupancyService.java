package com.project.bluemoon.residency.service;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.property.dto.response.UnitSummaryResponse;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;
import com.project.bluemoon.property.service.UnitService;
import com.project.bluemoon.residency.dto.request.LeaveOccupancyRequest;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
import com.project.bluemoon.residency.dto.request.TransferOccupancyRequest;
import com.project.bluemoon.residency.dto.response.OccupancyChangePageResponse;
import com.project.bluemoon.residency.dto.response.OccupancyChangeResponse;
import com.project.bluemoon.residency.dto.response.OccupancyPageResponse;
import com.project.bluemoon.residency.dto.response.OccupancyResponse;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdOccupancy;
import com.project.bluemoon.residency.entity.HouseholdOccupancyChange;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.entity.MemberRole;
import com.project.bluemoon.residency.entity.OccupancyChangeType;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyChangeRepository;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HouseholdOccupancyService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final HouseholdRepository households;
    private final HouseholdMembershipRepository memberships;
    private final HouseholdOccupancyRepository occupancies;
    private final HouseholdOccupancyChangeRepository changes;
    private final UnitService units;
    private final Clock clock;

    public HouseholdOccupancyService(HouseholdRepository households,
                                     HouseholdMembershipRepository memberships,
                                     HouseholdOccupancyRepository occupancies,
                                     HouseholdOccupancyChangeRepository changes,
                                     UnitService units, Clock clock) {
        this.households = households;
        this.memberships = memberships;
        this.occupancies = occupancies;
        this.changes = changes;
        this.units = units;
        this.clock = clock;
    }

    @Transactional
    public OccupancyResponse moveIn(long householdId, MoveInRequest request) {
        long actorId = requireManagerAccountId();
        Household household = activeHouseholdForUpdate(householdId);
        UnitSummaryResponse unit = eligibleUnitForUpdate(request.unitId());
        requireAfterHeadStart(householdId, request.validFrom());
        if (occupancies.householdOverlapsOpenEnd(householdId, request.validFrom())) {
            throw new ConflictException("HOUSEHOLD_OCCUPANCY_OVERLAP", "Hộ đã có nơi ở trong khoảng này");
        }
        if (occupancies.unitOverlapsOpenEnd(unit.id(), request.validFrom())) {
            throw new ConflictException("UNIT_OCCUPANCY_OVERLAP", "Căn đã có hộ trong khoảng này");
        }
        Instant now = clock.instant();
        try {
            HouseholdOccupancy occupancy = occupancies.saveAndFlush(new HouseholdOccupancy(
                    household, unit.id(), request.validFrom(), actorId, now));
            HouseholdOccupancyChange change = changes.saveAndFlush(new HouseholdOccupancyChange(
                    household, OccupancyChangeType.MOVE_IN, request.validFrom(), null,
                    occupancy.getId(), actorId, now));
            occupancy.setOriginChangeId(change.getId());
            occupancies.flush();
            return toResponse(occupancy);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("OCCUPANCY_CONSTRAINT", "Quan hệ cư trú xung đột với dữ liệu hiện có");
        }
    }

    @Transactional
    public OccupancyResponse transfer(long householdId, TransferOccupancyRequest request) {
        long actorId = requireManagerAccountId();
        Household household = activeHouseholdForUpdate(householdId);
        HouseholdOccupancy source = occupancies.findByHousehold_IdAndValidToIsNull(householdId)
                .orElseThrow(() -> new ConflictException("OCCUPANCY_NOT_OPEN", "Hộ chưa có căn đang mở"));
        LocalDate on = request.transferDate();
        if (!on.isAfter(source.getValidFrom())) {
            throw new ConflictException("INVALID_OCCUPANCY_DATE", "Ngày chuyển phải sau ngày nhận căn cũ");
        }
        if (source.getUnitId().equals(request.unitId())) {
            throw new ConflictException("SAME_UNIT", "Căn mới phải khác căn cũ");
        }
        UnitSummaryResponse targetUnit = eligibleUnitForUpdate(request.unitId());
        if (occupancies.unitOverlapsOpenEnd(targetUnit.id(), on)) {
            throw new ConflictException("UNIT_OCCUPANCY_OVERLAP", "Căn mới đã có hộ trong khoảng này");
        }
        Instant now = clock.instant();
        try {
            source.end(on, actorId, now);
            occupancies.flush();
            HouseholdOccupancy target = occupancies.saveAndFlush(new HouseholdOccupancy(
                    household, targetUnit.id(), on, actorId, now));
            HouseholdOccupancyChange change = changes.saveAndFlush(new HouseholdOccupancyChange(
                    household, OccupancyChangeType.TRANSFER, on, source.getId(),
                    target.getId(), actorId, now));
            source.setEndedByChangeId(change.getId());
            target.setOriginChangeId(change.getId());
            occupancies.flush();
            return toResponse(target);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("OCCUPANCY_CONSTRAINT", "Quan hệ cư trú xung đột với dữ liệu hiện có");
        }
    }

    @Transactional
    public OccupancyResponse leave(long householdId, long occupancyId,
                                   LeaveOccupancyRequest request) {
        long actorId = requireManagerAccountId();
        Household household = activeHouseholdForUpdate(householdId);
        HouseholdOccupancy occupancy = findOccupancy(householdId, occupancyId);
        if (occupancy.getValidTo() != null) {
            throw new ConflictException("OCCUPANCY_NOT_OPEN", "Quan hệ cư trú đã kết thúc");
        }
        if (!request.validTo().isAfter(occupancy.getValidFrom())) {
            throw new ConflictException("INVALID_OCCUPANCY_DATE", "Ngày rời phải sau ngày nhận căn");
        }
        Instant now = clock.instant();
        occupancy.end(request.validTo(), actorId, now);
        occupancies.flush();
        HouseholdOccupancyChange change = changes.saveAndFlush(new HouseholdOccupancyChange(
                household, OccupancyChangeType.LEAVE, request.validTo(), occupancyId,
                null, actorId, now));
        occupancy.setEndedByChangeId(change.getId());
        occupancies.flush();
        return toResponse(occupancy);
    }

    @Transactional(readOnly = true)
    public OccupancyPageResponse listForHousehold(long householdId, LocalDate on, int page, int size) {
        requireManagerAccountId();
        requirePage(page, size);
        findHousehold(householdId);
        Page<HouseholdOccupancy> result = occupancies.pageForHousehold(householdId, on, pageRequest(page, size));
        return toPage(result);
    }

    @Transactional(readOnly = true)
    public OccupancyPageResponse listForUnit(long unitId, LocalDate on, int page, int size) {
        requireManagerAccountId();
        requirePage(page, size);
        units.findSummary(unitId);
        Page<HouseholdOccupancy> result = occupancies.pageForUnit(unitId, on, pageRequest(page, size));
        return toPage(result);
    }

    @Transactional(readOnly = true)
    public OccupancyChangePageResponse listChanges(long householdId, int page, int size) {
        requireManagerAccountId();
        requirePage(page, size);
        findHousehold(householdId);
        Page<HouseholdOccupancyChange> result = changes.findByHousehold_Id(householdId,
                PageRequest.of(page, size, Sort.by("recordedAt").ascending().and(Sort.by("id"))));
        return new OccupancyChangePageResponse(result.getContent().stream().map(this::toChangeResponse).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public OccupancyChangeResponse cancel(long householdId, long changeId) {
        long actorId = requireManagerAccountId();
        activeHouseholdForUpdate(householdId);
        HouseholdOccupancyChange change = changes.findByIdAndHousehold_Id(changeId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Lịch cư trú", "id", changeId));
        if (change.getCancelledAt() != null) {
            throw new ConflictException("CANCELLATION_NOT_SCHEDULED", "Lịch đã hủy");
        }
        if (!change.getEffectiveOn().isAfter(LocalDate.now(clock.withZone(BUSINESS_ZONE)))) {
            throw new ConflictException("CANCELLATION_ALREADY_EFFECTIVE", "Lịch đã có hiệu lực");
        }
        if (change.getType() == OccupancyChangeType.MOVE_IN) {
            cancelMoveIn(householdId, change);
        } else if (change.getType() == OccupancyChangeType.TRANSFER) {
            cancelTransfer(householdId, change);
        } else {
            cancelLeave(householdId, change);
        }
        change.cancel(actorId, clock.instant());
        changes.flush();
        return toChangeResponse(change);
    }

    private void cancelMoveIn(long householdId, HouseholdOccupancyChange change) {
        HouseholdOccupancy target = findOccupancy(householdId, change.getTargetOccupancyId());
        requireUnchangedTarget(target, change);
        occupancies.delete(target);
        occupancies.flush();
    }

    private void cancelTransfer(long householdId, HouseholdOccupancyChange change) {
        HouseholdOccupancy target = findOccupancy(householdId, change.getTargetOccupancyId());
        HouseholdOccupancy source = findOccupancy(householdId, change.getSourceOccupancyId());
        requireUnchangedTarget(target, change);
        requireEndedByChange(source, change);
        units.lockSummaryForOccupancy(source.getUnitId());
        occupancies.delete(target);
        occupancies.flush();
        requireNoOverlapForReopen(source);
        source.reopen();
        occupancies.flush();
    }

    private void cancelLeave(long householdId, HouseholdOccupancyChange change) {
        HouseholdOccupancy source = findOccupancy(householdId, change.getSourceOccupancyId());
        requireEndedByChange(source, change);
        units.lockSummaryForOccupancy(source.getUnitId());
        requireNoOverlapForReopen(source);
        source.reopen();
        occupancies.flush();
    }

    private void requireUnchangedTarget(HouseholdOccupancy target, HouseholdOccupancyChange change) {
        if (!change.getId().equals(target.getOriginChangeId()) || target.getValidTo() != null) {
            throw new ConflictException("CANCELLATION_DEPENDENCY", "Cần hủy biến động cư trú sau trước");
        }
    }

    private void requireEndedByChange(HouseholdOccupancy source, HouseholdOccupancyChange change) {
        if (!change.getId().equals(source.getEndedByChangeId())
                || !change.getEffectiveOn().equals(source.getValidTo())) {
            throw new ConflictException("CANCELLATION_DEPENDENCY", "Lịch cư trú đã thay đổi sau đó");
        }
    }

    private void requireNoOverlapForReopen(HouseholdOccupancy source) {
        if (occupancies.householdOverlapsOpenEndExcept(source.getHousehold().getId(),
                source.getId(), source.getValidFrom())
                || occupancies.unitOverlapsOpenEndExcept(source.getUnitId(),
                source.getId(), source.getValidFrom())) {
            throw new ConflictException("OCCUPANCY_OVERLAP", "Không thể khôi phục vì lịch cư trú chồng lấn");
        }
    }

    private void requireAfterHeadStart(long householdId, LocalDate on) {
        LocalDate firstHeadStart = memberships
                .findByHousehold_IdAndRoleOrderByValidFromAscIdAsc(householdId, MemberRole.HEAD)
                .stream().findFirst()
                .map(membership -> membership.getValidFrom())
                .orElseThrow(() -> new ConflictException("HOUSEHOLD_HEAD_MISSING", "Hộ chưa có chủ hộ"));
        if (on.isBefore(firstHeadStart)) {
            throw new ConflictException("OCCUPANCY_BEFORE_HEAD", "Ngày nhận căn trước ngày bắt đầu hộ");
        }
    }

    private UnitSummaryResponse eligibleUnitForUpdate(long unitId) {
        UnitSummaryResponse unit = units.lockSummaryForOccupancy(unitId);
        if (unit.status() != UnitStatus.ACTIVE
                || (unit.unitType() != UnitType.APARTMENT && unit.unitType() != UnitType.PENTHOUSE)) {
            throw new ConflictException("UNIT_NOT_RESIDENTIAL_ACTIVE", "Căn không phải căn ở đang hoạt động");
        }
        return unit;
    }

    private Household activeHouseholdForUpdate(long householdId) {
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

    private HouseholdOccupancy findOccupancy(long householdId, long occupancyId) {
        return occupancies.findByIdAndHousehold_Id(occupancyId, householdId)
                .orElseThrow(() -> new ResourceNotFoundException("Cư trú", "id", occupancyId));
    }

    private PageRequest pageRequest(int page, int size) {
        return PageRequest.of(page, size, Sort.by("validFrom").ascending().and(Sort.by("id")));
    }

    private void requirePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("INVALID_PAGE", "Page hoặc size không hợp lệ");
        }
    }

    private OccupancyPageResponse toPage(Page<HouseholdOccupancy> result) {
        return new OccupancyPageResponse(result.getContent().stream().map(this::toResponse).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    private OccupancyResponse toResponse(HouseholdOccupancy occupancy) {
        return new OccupancyResponse(occupancy.getId(), occupancy.getHousehold().getId(),
                occupancy.getUnitId(), occupancy.getValidFrom(), occupancy.getValidTo(),
                occupancy.getRecordedByAccountId(), occupancy.getRecordedAt());
    }

    private OccupancyChangeResponse toChangeResponse(HouseholdOccupancyChange change) {
        return new OccupancyChangeResponse(change.getId(), change.getHousehold().getId(),
                change.getType(), change.getEffectiveOn(), change.getSourceOccupancyId(),
                change.getTargetOccupancyId(), change.getRecordedByAccountId(), change.getRecordedAt(),
                change.getCancelledByAccountId(), change.getCancelledAt());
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
