package com.project.bluemoon.property.service;

import com.project.bluemoon.property.dto.request.SaveDraftUnitRequest;
import com.project.bluemoon.property.dto.response.PageResponse;
import com.project.bluemoon.property.dto.response.UnitResponse;
import com.project.bluemoon.property.dto.response.UnitSummaryResponse;
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.property.repository.UnitSearchCriteria;
import com.project.bluemoon.property.repository.UnitSpecifications;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UnitService {
    private final UnitRepository units;
    private final PropertyActor actor;
    private final Clock clock;

    public UnitService(UnitRepository units, PropertyActor actor, Clock clock) {
        this.units = units;
        this.actor = actor;
        this.clock = clock;
    }

    @Transactional
    public UnitResponse create(SaveDraftUnitRequest request) {
        long actorId = actor.requireManagerAccountId();
        String code = normalizedCode(request.unitCode());
        if (units.existsByUnitCode(code)) {
            throw new ConflictException("UNIT_CODE_ALREADY_EXISTS", "Unit code already exists");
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
    public UnitSummaryResponse findSummary(long id) {
        UnitEntity unit = units.findById(id).orElseThrow(() -> notFound(id));
        return toSummaryResponse(unit);
    }

    /** Serializes occupancy writes targeting the same unit. Caller owns the transaction. */
    @Transactional
    public UnitSummaryResponse lockSummaryForOccupancy(long id) {
        return toSummaryResponse(units.lockById(id).orElseThrow(() -> notFound(id)));
    }

    @Transactional(readOnly = true)
    public UnitResponse get(long id) {
        actor.requireUnitViewerAccountId();
        return toResponse(units.findById(id).orElseThrow(() -> notFound(id)));
    }

    @Transactional(readOnly = true)
    public PageResponse<UnitResponse> search(UnitSearchCriteria filter, int page, int size) {
        actor.requireUnitViewerAccountId();
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("INVALID_PAGE", "Page or size is invalid");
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

    @Transactional
    public UnitResponse activate(long id) {
        actor.requireManagerAccountId();
        UnitEntity unit = units.lockById(id).orElseThrow(() -> notFound(id));
        if (unit.getStatus() != UnitStatus.DRAFT || unit.getBillableAreaM2() == null) {
            throw new ConflictException("UNIT_CANNOT_ACTIVATE", "Draft unit with area required");
        }
        unit.activate(clock.instant());
        return toResponse(units.saveAndFlush(unit));
    }

    @Transactional
    public UnitResponse update(long id, SaveDraftUnitRequest request) {
        actor.requireManagerAccountId();
        UnitEntity unit = units.lockById(id).orElseThrow(() -> notFound(id));
        String code = normalizedCode(request.unitCode());
        units.findByUnitCode(code)
                .filter(existing -> !existing.getId().equals(unit.getId()))
                .ifPresent(existing -> {
                    throw new ConflictException(
                            "UNIT_CODE_ALREADY_EXISTS", "Unit code already exists");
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
                        "ACTIVE_UNIT_FIELDS_IMMUTABLE",
                        "Unit type and billable area cannot change after activation");
            }
            unit.updateActiveLocation(code, request.floorNumber());
        }
        return toResponse(saveWithUniqueGuard(unit));
    }

    @Transactional
    public void deleteDraft(long id) {
        actor.requireManagerAccountId();
        UnitEntity unit = units.lockById(id).orElseThrow(() -> notFound(id));
        if (unit.getStatus() != UnitStatus.DRAFT) {
            throw new ConflictException(
                    "ONLY_DRAFT_UNIT_CAN_BE_DELETED", "Only a draft unit can be deleted");
        }
        units.delete(unit);
        units.flush();
    }

    private UnitEntity saveWithUniqueGuard(UnitEntity unit) {
        try {
            return units.saveAndFlush(unit);
        } catch (DataIntegrityViolationException ex) {
            if (isUnitCodeUniqueViolation(ex)) {
                throw new ConflictException("UNIT_CODE_ALREADY_EXISTS", "Unit code already exists");
            }
            throw new ConflictException("UNIT_CONSTRAINT", "Unit conflicts with database rule");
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
            throw new BusinessException("UNIT_CODE_INVALID", "Unit code is required");
        }
        return code.trim().toUpperCase(Locale.ROOT);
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

    private UnitSummaryResponse toSummaryResponse(UnitEntity unit) {
        return new UnitSummaryResponse(
                unit.getId(),
                unit.getUnitCode(),
                unit.getUnitType(),
                unit.getBillableAreaM2(),
                unit.getStatus());
    }
}
