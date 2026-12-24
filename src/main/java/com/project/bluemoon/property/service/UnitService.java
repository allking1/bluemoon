package com.project.bluemoon.property.service;

import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.property.api.UnitDetailSnapshot;
import com.project.bluemoon.property.api.UnitSummary;
import com.project.bluemoon.property.dto.request.SaveDraftUnitRequest;
import com.project.bluemoon.property.dto.request.UpdateUnitRequest;
import com.project.bluemoon.property.dto.response.UnitResponse;
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.property.repository.UnitSearchCriteria;
import com.project.bluemoon.property.repository.UnitSpecifications;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import com.project.bluemoon.security.CurrentAccount;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UnitService {
    private static final Logger log = LoggerFactory.getLogger(UnitService.class);
    private static final Pattern NORMALIZED_CODE_PATTERN = Pattern.compile("^[A-Z0-9_-]{1,40}$");

    private final UnitRepository units;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    public UnitService(UnitRepository units, CurrentAccount currentAccount, Clock clock) {
        this.units = units;
        this.currentAccount = currentAccount;
        this.clock = clock;
    }

    @Transactional
    public UnitResponse create(SaveDraftUnitRequest request) {
        long actorId = currentAccount.requireActiveManager();
        String code = normalizedCode(request.unitCode());
        if (units.existsByUnitCode(code)) {
            throw new ConflictException(PropertyErrors.UNIT_CODE_ALREADY_EXISTS, "Unit code already exists");
        }
        UnitEntity unit = new UnitEntity(
                code,
                request.floorNumber(),
                request.unitType(),
                request.billableAreaM2(),
                actorId,
                clock.instant());
        return toResponse(saveWithUniqueGuard(unit));
    }

    /**
     * Contract đọc thông tin căn cho các module khác (residency, billing).
     * Không kiểm tra role HTTP bên trong.
     */
    @Transactional(readOnly = true)
    public UnitSummary findSummary(long id) {
        UnitEntity unit = units.findById(id).orElseThrow(() -> notFound(id));
        return toSummary(unit);
    }

    /**
     * Contract cho notification/residency: trả danh sách unitId đang ACTIVE thuộc các tầng yêu cầu.
     */
    @Transactional(readOnly = true)
    public List<Long> findActiveUnitIdsByFloors(Collection<Integer> floorNumbers){
        if (floorNumbers == null || floorNumbers.isEmpty()) {
            return List.of();
        }
        Set<Short> floors = new LinkedHashSet<>();
        for (Integer floor : floorNumbers){
            if (floor != null && floor >= Short.MIN_VALUE && floor <= Short.MAX_VALUE){
                floors.add(floor.shortValue());
            }
        }
        if (floors.isEmpty()){
            return List.of();
        }
        return units.findIdsByStatusAndFloorNumberIn(UnitStatus.ACTIVE, floors);
    }
    /**
     * Contract cho notification/residency: lọc các unitId hợp lệ tồn tại và đang ACTIVE.
     */
    @Transactional(readOnly = true)
    public Set<Long> filterActiveUnitIds(Collection<Long> unitIds) {
        if (unitIds == null || unitIds.isEmpty()) {
            return Set.of();
        }
        Set<Long> normalizedIds = new LinkedHashSet<>();
        for (Long id : unitIds) {
            if (id != null && id > 0) {
                normalizedIds.add(id);
            }
        }
        if (normalizedIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(units.findIdsByStatusAndIdIn(UnitStatus.ACTIVE, normalizedIds));
    }
    /**
     * Contract cho residency: trả danh sách chi tiết căn hộ đang ACTIVE theo tập ID (không khóa dòng).
     */
    @Transactional(readOnly = true)
    public List<UnitDetailSnapshot> findActiveUnitDetailsByIds(Collection<Long> unitIds) {
        if (unitIds == null || unitIds.isEmpty()) {
            return List.of();
        }
        Set<Long> normalizedIds = new LinkedHashSet<>();
        for (Long id : unitIds) {
            if (id != null && id > 0) {
                normalizedIds.add(id);
            }
        }
        if (normalizedIds.isEmpty()) {
            return List.of();
        }
        return units.findAllByStatusAndIdInOrderByIdAsc(UnitStatus.ACTIVE, normalizedIds).stream()
                .map(u -> new UnitDetailSnapshot(
                        u.getId(),
                        u.getUnitCode(),
                        u.getFloorNumber(),
                        com.project.bluemoon.property.api.UnitType.valueOf(u.getUnitType().name()),
                        u.getBillableAreaM2(),
                        com.project.bluemoon.property.api.UnitStatus.valueOf(u.getStatus().name()),
                        u.getActivatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public UnitResponse get(long id) {
        currentAccount.requireActiveViewer();
        return toResponse(units.findById(id).orElseThrow(() -> notFound(id)));
    }

    @Transactional(readOnly = true)
    public PageResponse<UnitResponse> search(UnitSearchCriteria filter, int page, int size) {
        currentAccount.requireActiveViewer();
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException(PropertyErrors.INVALID_PAGE, "Page or size is invalid");
        }
        UnitSearchCriteria effectiveFilter = filter != null
                ? filter
                : new UnitSearchCriteria(null, null, null, null);
        Page<UnitEntity> result = units.findAll(
                UnitSpecifications.matches(effectiveFilter),
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id")));
        List<UnitResponse> items = result.getContent().stream()
                .map(this::toResponse)
                .toList();
        return new PageResponse<>(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public List<UnitSummary> findAllActiveSummaries() {
        return units.findAllByStatusOrderByIdAsc(UnitStatus.ACTIVE).stream()
                .map(this::toSummary)
                .toList();
    }
    @Transactional
    public UnitResponse activate(long id) {
        currentAccount.requireActiveManager();
        UnitEntity unit = units.lockById(id).orElseThrow(() -> notFound(id));
        if (unit.getStatus() != UnitStatus.DRAFT || unit.getBillableAreaM2() == null) {
            throw new ConflictException(PropertyErrors.UNIT_CANNOT_ACTIVATE, "Draft unit with area required");
        }
        unit.activate(clock.instant());
        return toResponse(units.saveAndFlush(unit));
    }

    @Transactional
    public UnitResponse update(long id, UpdateUnitRequest request) {
        currentAccount.requireActiveManager();
        UnitEntity unit = units.lockById(id).orElseThrow(() -> notFound(id));
        if(!Objects.equals(unit.getVersion(), request.version())){
            throw new ConflictException(
                    PropertyErrors.UNIT_VERSION_CONFLICT, "Unit was modified by another request");
        }
        String code = normalizedCode(request.unitCode());
        units.findByUnitCode(code)
                .filter(existing -> !existing.getId().equals(unit.getId()))
                .ifPresent(existing -> {
                    throw new ConflictException(
                            PropertyErrors.UNIT_CODE_ALREADY_EXISTS, "Unit code already exists");
                });
        if (unit.getStatus() == UnitStatus.DRAFT) {
            unit.replaceDraft(
                    code,
                    request.floorNumber(),
                    request.unitType(),
                    request.billableAreaM2());
        } else {
            boolean typeChanged = unit.getUnitType() != request.unitType();
            boolean areaChanged = !sameDecimal(
                    unit.getBillableAreaM2(), request.billableAreaM2());
            if (typeChanged || areaChanged) {
                throw new ConflictException(
                        PropertyErrors.ACTIVE_UNIT_FIELDS_IMMUTABLE,
                        "Unit type and billable area cannot change after activation");
            }
            unit.updateActiveLocation(code, request.floorNumber());
        }
        return toResponse(saveWithUniqueGuard(unit));
    }

    @Transactional
    public void deleteDraft(long id) {
        currentAccount.requireActiveManager();
        UnitEntity unit = units.lockById(id).orElseThrow(() -> notFound(id));
        if (unit.getStatus() != UnitStatus.DRAFT) {
            throw new ConflictException(
                    PropertyErrors.ONLY_DRAFT_UNIT_CAN_BE_DELETED, "Only a draft unit can be deleted");
        }
        try {
            units.delete(unit);
            units.flush();
        } catch (DataIntegrityViolationException ex) {
            log.warn("Failed to delete draft unit due to integrity constraint", ex);
            throw new ConflictException(
                    PropertyErrors.UNIT_IN_USE,
                    "Unit cannot be deleted because it is referenced by other records");
        }
    }

    private UnitEntity saveWithUniqueGuard(UnitEntity unit) {
        try {
            return units.saveAndFlush(unit);
        } catch (DataIntegrityViolationException ex) {
            if (isUnitCodeUniqueViolation(ex)) {
                throw new ConflictException(
                        PropertyErrors.UNIT_CODE_ALREADY_EXISTS, "Unit code already exists");
            }
            log.warn("Failed to save unit due to integrity constraint", ex);
            throw new ConflictException(
                    PropertyErrors.UNIT_CONSTRAINT,
                    "Unit data conflicts with system integrity constraints");
        }
    }

    private static boolean sameDecimal(BigDecimal left, BigDecimal right) {
        return left == null
                ? right == null
                : right != null && left.compareTo(right) == 0;
    }

    private static boolean isUnitCodeUniqueViolation(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && namesUnitCodeConstraint(violation.getConstraintName())) {
                return true;
            }
            if (cause instanceof SQLException sql
                    && sql.getErrorCode() == 1062
                    && namesUnitCodeConstraint(sql.getMessage())) {
                return true;
            }
        }
        return false;
    }

    private static boolean namesUnitCodeConstraint(String value) {
        return value != null
                && value.toLowerCase(Locale.ROOT).contains("uq_unit_code");
    }

    private String normalizedCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(PropertyErrors.UNIT_CODE_INVALID, "Unit code is required");
        }
                String normalized = code.trim().toUpperCase(Locale.ROOT);
        if (!NORMALIZED_CODE_PATTERN.matcher(normalized).matches()) {
            throw new BusinessException(
                    PropertyErrors.UNIT_CODE_INVALID,
                    "Unit code must be 1..40 characters of [A-Z0-9_-]");
        }
        return normalized;
    }

    private ResourceNotFoundException notFound(long id) {
        return new ResourceNotFoundException("Unit", "id", id);
    }

    private UnitResponse toResponse(UnitEntity unit) {
        return new UnitResponse(
                unit.getId(),
                unit.getUnitCode(),
                unit.getFloorNumber(),
                unit.getUnitType(),
                unit.getBillableAreaM2(),
                unit.getStatus(),
                unit.getActivatedAt(),
                unit.getCreatedAt(),
                unit.getVersion());
    }

    private UnitSummary toSummary(UnitEntity unit) {
        return new UnitSummary(
                unit.getId(),
                unit.getUnitCode(),
                com.project.bluemoon.property.api.UnitType.valueOf(unit.getUnitType().name()),
                unit.getBillableAreaM2(),
                com.project.bluemoon.property.api.UnitStatus.valueOf(unit.getStatus().name()));
    }
}
