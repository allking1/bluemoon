package com.project.bluemoon.billing.service;

import com.project.bluemoon.billing.dto.request.CloseFeeRateRequest;
import com.project.bluemoon.billing.dto.request.CreateFeeRateRequest;
import com.project.bluemoon.billing.dto.request.CreateFeeTypeRequest;
import com.project.bluemoon.billing.dto.request.UpdateFeeTypeRequest;
import com.project.bluemoon.billing.dto.response.FeeRateResponse;
import com.project.bluemoon.billing.dto.response.FeeTypeResponse;
import com.project.bluemoon.billing.entity.FeeRateEntity;
import com.project.bluemoon.billing.entity.FeeTypeEntity;
import com.project.bluemoon.billing.entity.CalculationMethod;
import com.project.bluemoon.billing.entity.QuantitySource;
import com.project.bluemoon.billing.repository.FeeRateRepository;
import com.project.bluemoon.billing.repository.FeeTypeRepository;
import com.project.bluemoon.billing.repository.InvoiceLineRepository;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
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
public class FeePolicyService {
    private static final Logger log = LoggerFactory.getLogger(FeePolicyService.class);
    private static final Pattern FEE_CODE_PATTERN = Pattern.compile("^[A-Z0-9_-]{1,40}$");

    private final FeeTypeRepository feeTypes;
    private final FeeRateRepository feeRates;
    private final InvoiceLineRepository invoiceLines;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    public FeePolicyService(
            FeeTypeRepository feeTypes,
            FeeRateRepository feeRates,
            InvoiceLineRepository invoiceLines,
            CurrentAccount currentAccount,
            Clock clock) {
        this.feeTypes = feeTypes;
        this.feeRates = feeRates;
        this.invoiceLines = invoiceLines;
        this.currentAccount = currentAccount;
        this.clock = clock;
    }

    @Transactional
    public FeeTypeResponse createFeeType(CreateFeeTypeRequest request) {
        // [CONFIRMED: M2 / domain.md §5] Quyền cấu hình loại phí/giá thuộc MANAGER (ACTIVE); xem thuộc MANAGER + ACCOUNTANT
        long actorId = currentAccount.requireActiveManager();
        String code = normalizeFeeCode(request.feeCode());
        if (feeTypes.existsByFeeCode(code)) {
            throw new ConflictException(BillingErrors.FEE_CODE_EXISTS, "Fee code already exists");
        }
        FeeTypeEntity entity = new FeeTypeEntity(
                code,
                request.feeName().trim(),
                request.calculationMethod(),
                request.unitOfMeasure().trim(),
                request.mandatory(),
                request.active(),
                actorId,
                clock.instant());
        QuantitySource source = request.quantitySource() == null ? QuantitySource.MANUAL : request.quantitySource();
        validateQuantitySource(request.calculationMethod(), source);
        entity.changeQuantitySource(source);
        return toFeeTypeResponse(saveFeeTypeWithUniqueGuard(entity));
    }

    @Transactional(readOnly = true)
    public PageResponse<FeeTypeResponse> listFeeTypes(
            String feeCode,
            CalculationMethod calculationMethod,
            Boolean mandatory,
            Boolean active,
            int page,
            int size) {
        currentAccount.requireActiveViewer();
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException(BillingErrors.INVALID_PAGE, "Page or size is invalid");
        }
        String codeFilter = (feeCode == null || feeCode.isBlank())
                ? null
                : feeCode.trim().toUpperCase(Locale.ROOT);
        Page<FeeTypeEntity> result = feeTypes.search(
                codeFilter,
                calculationMethod,
                mandatory,
                active,
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id")));
        return PageResponse.from(result, this::toFeeTypeResponse);
    }

    @Transactional(readOnly = true)
    public FeeTypeResponse getFeeType(long feeTypeId) {
        currentAccount.requireActiveViewer();
        FeeTypeEntity entity = feeTypes.findById(feeTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("FeeType", "id", feeTypeId));
        return toFeeTypeResponse(entity);
    }

    @Transactional
    public FeeTypeResponse updateFeeType(long feeTypeId, UpdateFeeTypeRequest request) {
        // [CONFIRMED: M2 / domain.md §5] Quyền sửa loại phí: MANAGER (ACTIVE)
        currentAccount.requireActiveManager();
        FeeTypeEntity entity = feeTypes.lockById(feeTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("FeeType", "id", feeTypeId));
        if (!Objects.equals(entity.getVersion(), request.version())) {
            throw new ConflictException(
                    BillingErrors.FEE_TYPE_VERSION_CONFLICT,
                    "FeeType was modified by another request");
        }
        // [CONFIRMED: M3 / O-08] Cấm đổi calculationMethod nếu đã có đơn giá hoặc đã xuất hiện trên dòng hóa đơn
        if (entity.getCalculationMethod() != request.calculationMethod()
                && (feeRates.existsByFeeTypeId(feeTypeId) || invoiceLines.existsByFeeTypeId(feeTypeId))) {
            throw new ConflictException(
                    BillingErrors.FEE_TYPE_IN_USE,
                    "Cannot change calculationMethod when fee rates or invoice lines already exist");
        }
        QuantitySource source = request.quantitySource() == null
                ? entity.getQuantitySource() : request.quantitySource();
        validateQuantitySource(request.calculationMethod(), source);
        if (source != entity.getQuantitySource() && invoiceLines.existsByFeeTypeId(feeTypeId)) {
            throw new ConflictException(BillingErrors.FEE_TYPE_IN_USE,
                    "Cannot change quantitySource when invoice lines already exist");
        }
        entity.changeQuantitySource(source);
        entity.updateDetails(
                request.feeName().trim(),
                request.calculationMethod(),
                request.unitOfMeasure().trim(),
                request.mandatory(),
                request.active());
        return toFeeTypeResponse(saveFeeTypeWithUniqueGuard(entity));
    }

    @Transactional
    public FeeRateResponse createFeeRate(long feeTypeId, CreateFeeRateRequest request) {
        // [CONFIRMED: M2 / domain.md §5] Quyền thêm đơn giá: MANAGER (ACTIVE)
        long actorId = currentAccount.requireActiveManager();
        FeeTypeEntity feeType = feeTypes.lockById(feeTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("FeeType", "id", feeTypeId));
        if (feeType.getCalculationMethod() == CalculationMethod.EXTERNAL_AMOUNT) {
            throw new BusinessException(
                    BillingErrors.FEE_TYPE_METHOD_MISMATCH,
                    "EXTERNAL_AMOUNT fee type does not use fee_rate");
        }
        // [CONFIRMED: M3 / O-08] Cho phép validFrom ở quá khứ/hôm nay/tương lai theo [validFrom, validTo) để cấu hình trước bảng giá kỳ mới
        if (request.validTo() != null && !request.validTo().isAfter(request.validFrom())) {
            throw new BusinessException(
                    BillingErrors.INVALID_EFFECTIVE_PERIOD,
                    "validTo must be strictly after validFrom");
        }
        if (feeRates.existsOverlapping(
                feeTypeId, request.unitType(), request.validFrom(), request.validTo())) {
            throw new ConflictException(
                    BillingErrors.FEE_RATE_OVERLAP,
                    "Fee rate overlaps an existing validity period for this unit type");
        }
        FeeRateEntity rate = new FeeRateEntity(
                feeTypeId,
                request.unitType(),
                request.unitPrice(),
                request.validFrom(),
                request.validTo(),
                actorId,
                clock.instant());
        return toFeeRateResponse(saveFeeRateWithUniqueGuard(rate));
    }

    @Transactional(readOnly = true)
    public List<FeeRateResponse> listFeeRates(
            long feeTypeId, UnitType unitType, LocalDate effectiveOn) {
        currentAccount.requireActiveViewer();
        if (!feeTypes.existsById(feeTypeId)) {
            throw new ResourceNotFoundException("FeeType", "id", feeTypeId);
        }
        return feeRates.searchByFeeType(feeTypeId, unitType, effectiveOn).stream()
                .map(this::toFeeRateResponse)
                .toList();
    }

    @Transactional
    public FeeRateResponse closeFeeRate(
            long feeTypeId, long feeRateId, CloseFeeRateRequest request) {
        long actorId = currentAccount.requireActiveManager();
        if (!feeTypes.existsById(feeTypeId)) {
            throw new ResourceNotFoundException("FeeType", "id", feeTypeId);
        }
        FeeRateEntity rate = feeRates.lockByIdAndFeeTypeId(feeRateId, feeTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("FeeRate", "id", feeRateId));
        LocalDate validTo = request.validTo();
        if (!validTo.isAfter(rate.getValidFrom())) {
            throw new BusinessException(
                    BillingErrors.INVALID_EFFECTIVE_PERIOD,
                    "validTo must be strictly after validFrom");
        }
        if (rate.getValidTo() != null && !validTo.isBefore(rate.getValidTo())) {
            throw new ConflictException(
                    BillingErrors.FEE_RATE_ALREADY_CLOSED,
                    "Fee rate already ends on or before requested validTo");
        }
        rate.closeAt(validTo, actorId, clock.instant());
        return toFeeRateResponse(saveFeeRateWithUniqueGuard(rate));
    }

    private static void validateQuantitySource(CalculationMethod method, QuantitySource source) {
        if (source != QuantitySource.MANUAL && method != CalculationMethod.QUANTITY_RATE) {
            throw new BusinessException("INVALID_QUANTITY_SOURCE", "Automatic quantity requires QUANTITY_RATE");
        }
    }

    private FeeTypeEntity saveFeeTypeWithUniqueGuard(FeeTypeEntity entity) {
        try {
            return feeTypes.saveAndFlush(entity);
        } catch (DataIntegrityViolationException ex) {
            if (containsConstraint(ex, "uq_fee_code")) {
                throw new ConflictException(
                        BillingErrors.FEE_CODE_EXISTS, "Fee code already exists");
            }
            if (containsConstraint(ex, "uq_fee_active_auto_quantity_source")) {
                throw new ConflictException("QUANTITY_SOURCE_ALREADY_EXISTS",
                        "An active fee type already uses this quantity source");
            }
            log.warn("Integrity constraint violation when saving FeeType", ex);
            throw new ConflictException(
                    BillingErrors.BILLING_CONSTRAINT,
                    "Fee type violates system integrity constraints");
        }
    }

    private FeeRateEntity saveFeeRateWithUniqueGuard(FeeRateEntity entity) {
        try {
            return feeRates.saveAndFlush(entity);
        } catch (DataIntegrityViolationException ex) {
            if (containsConstraint(ex, "uq_fee_rate_start")
                    || containsConstraint(ex, "uq_fee_rate_open")) {
                throw new ConflictException(
                        BillingErrors.FEE_RATE_OVERLAP,
                        "Fee rate conflicts with an existing rate period");
            }
            log.warn("Integrity constraint violation when saving FeeRate", ex);
            throw new ConflictException(
                    BillingErrors.BILLING_CONSTRAINT,
                    "Fee rate violates system integrity constraints");
        }
    }

    private static String normalizeFeeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException(BillingErrors.FEE_CODE_INVALID, "feeCode is required");
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        if (!FEE_CODE_PATTERN.matcher(normalized).matches()) {
            throw new BusinessException(
                    BillingErrors.FEE_CODE_INVALID,
                    "feeCode must be 1..40 characters of [A-Z0-9_-]");
        }
        return normalized;
    }

    private static boolean containsConstraint(Throwable error, String constraintName) {
        String needle = constraintName.toLowerCase(Locale.ROOT);
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && violation.getConstraintName() != null
                    && violation.getConstraintName().toLowerCase(Locale.ROOT).contains(needle)) {
                return true;
            }
            if (cause instanceof SQLException sql
                    && sql.getErrorCode() == 1062
                    && sql.getMessage() != null
                    && sql.getMessage().toLowerCase(Locale.ROOT).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private FeeTypeResponse toFeeTypeResponse(FeeTypeEntity e) {
        return new FeeTypeResponse(
                e.getId(),
                e.getFeeCode(),
                e.getFeeName(),
                e.getCalculationMethod(),
                e.getUnitOfMeasure(),
                e.isMandatory(),
                e.isActive(),
                e.getCreatedAt(),
                e.getVersion(),
                e.getQuantitySource());
    }

    private FeeRateResponse toFeeRateResponse(FeeRateEntity e) {
        return new FeeRateResponse(
                e.getId(),
                e.getFeeTypeId(),
                e.getUnitType(),
                e.getUnitPrice(),
                e.getValidFrom(),
                e.getValidTo(),
                e.getRecordedAt(),
                e.getClosedByAccountId(),
                e.getClosedAt());
    }
}