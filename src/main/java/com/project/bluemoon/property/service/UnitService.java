package com.project.bluemoon.property.service;

import com.project.bluemoon.property.dto.request.SaveDraftUnitRequest;
import com.project.bluemoon.property.dto.response.PageResponse;
import com.project.bluemoon.property.dto.response.UnitResponse;
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.repository.UnitRepository;
import java.time.Clock;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;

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
    public UnitResponse create(SaveDraftUnitRequest request){
        long actorId = actor.requireManagerAccountId();
        String code = normalizedCode(request.unitCode());
        if (units.existsByUnitCode(code)) {
            throw new PropertyException("UNIT_CODE_ALREADY_EXISTS", "Unit code already exists");
    }
        UnitEntity unit = new UnitEntity(code, request.floorNumber(), request.unitType(), request.billableAreaM2(), actorId, clock.instant());
        return toResponse(saveWithUniqueGuard(unit));
    }

    @Transactional(readOnly = true)
    public UnitResponse get(long id){
        actor.requireManagerAccountId();
        return toResponse(units.findById(id).orElseThrow(() -> notFound(id)));
    }

    @Transactional(readOnly = true)
    public PageResponse<UnitResponse> list(int page, int size) {
        actor.requireManagerAccountId();
        if (page < 0 || size < 1 || size > 100) {
            throw new PropertyException("INVALID_PAGE", "Invalid page or size");
        }
        Page<UnitEntity> result = units.findAll(
            PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id")));
        return new PageResponse<>(result.map(this::toResponse).getContent(),
            result.getNumber(), result.getSize(),
            result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public UnitResponse replaceDraft(long id, SaveDraftUnitRequest request) {
        actor.requireManagerAccountId();
        UnitEntity unit = units.lockById(id).orElseThrow(() -> notFound(id));
        if (unit.getStatus() != UnitStatus.DRAFT) {
            throw new PropertyException("UNIT_NOT_DRAFT", "Only draft unit can be changed");
        }
        unit.replaceDraft(normalizedCode(request.unitCode()), request.floorNumber(),
            request.unitType(), request.billableAreaM2());
        return toResponse(saveWithUniqueGuard(unit));
    }

    @Transactional
    public UnitResponse activate(long id) {
        actor.requireManagerAccountId();
        UnitEntity unit = units.lockById(id).orElseThrow(() -> notFound(id));
        if (unit.getStatus() != UnitStatus.DRAFT || unit.getBillableAreaM2() == null) {
            throw new PropertyException("UNIT_CANNOT_ACTIVATE", "Draft unit with area required");
        }
        unit.activate(clock.instant());
        return toResponse(units.saveAndFlush(unit));
    }

    private UnitEntity saveWithUniqueGuard(UnitEntity unit) {
        try {
            return units.saveAndFlush(unit);
        } catch (DataIntegrityViolationException ex) {
            if (isUnitCodeUniqueViolation(ex)) {
                throw new PropertyException("UNIT_CODE_ALREADY_EXISTS", "Unit code already exists", ex);
            }
            throw new PropertyException("UNIT_CONSTRAINT", "Unit conflicts with database rule", ex);
        }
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
                throw new PropertyException("UNIT_CODE_INVALID", "Unit code is required");
            }
            return code.trim().toUpperCase(Locale.ROOT);
        }

    private PropertyException notFound(long id) {
        return new PropertyException("UNIT_NOT_FOUND", "Unit not found: " + id);
    }

    private UnitResponse toResponse(UnitEntity unit) {
        return new UnitResponse(unit.getId(), unit.getUnitCode(), unit.getFloorNumber(),
            unit.getUnitType(), unit.getBillableAreaM2(), unit.getStatus(),
            unit.getActivatedAt(), unit.getCreatedAt(), unit.getVersion());
    }

}
