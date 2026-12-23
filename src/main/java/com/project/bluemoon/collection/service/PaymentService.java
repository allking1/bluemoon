package com.project.bluemoon.collection.service;

import com.project.bluemoon.billing.api.BillingObligationGateway;
import com.project.bluemoon.billing.api.FeeAllocationCommand;
import com.project.bluemoon.billing.api.FeeReceiptAllocation;
import com.project.bluemoon.collection.dto.request.ReceiptAllocationRequest;
import com.project.bluemoon.collection.dto.request.RecordPaymentRequest;
import com.project.bluemoon.collection.dto.request.VoidPaymentRequest;
import com.project.bluemoon.collection.dto.response.PaymentResponse;
import com.project.bluemoon.collection.dto.response.PaymentSummaryResponse;
import com.project.bluemoon.collection.dto.response.ReceiptResponse;
import com.project.bluemoon.collection.entity.PaymentEntity;
import com.project.bluemoon.collection.entity.PaymentMethod;
import com.project.bluemoon.collection.entity.PaymentStatus;
import com.project.bluemoon.collection.entity.ReceiptEntity;
import com.project.bluemoon.collection.entity.ReceiptPurposeType;
import com.project.bluemoon.collection.repository.PaymentRepository;
import com.project.bluemoon.collection.repository.PaymentSpecifications;
import com.project.bluemoon.contribution.api.ContributionTargetValidator;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import com.project.bluemoon.shared.time.TimeConstants;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PaymentService {
    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final Pattern IDEMPOTENCY_KEY_PATTERN = Pattern.compile("^[!-~]{1,64}$");
    private static final DateTimeFormatter DOC_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");
    // Khoảng giá trị của DATETIME trong MySQL.
    private static final Instant MIN_DATETIME = Instant.parse("1000-01-01T00:00:00Z");
    private static final Instant MAX_DATETIME = Instant.parse("9999-12-31T00:00:00Z");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat HEX = HexFormat.of().withUpperCase();

    private final PaymentRepository payments;
    private final BillingObligationGateway billingObligationGateway;
    private final ContributionTargetValidator contributionTargetValidator;
    private final CollectionPersonLookup collectionPersonLookup;
    private final CurrentAccount currentAccount;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationEventPublisher eventPublisher;

    public PaymentService(
            PaymentRepository payments,
            BillingObligationGateway billingObligationGateway,
            ContributionTargetValidator contributionTargetValidator,
            CollectionPersonLookup collectionPersonLookup,
            CurrentAccount currentAccount,
            Clock clock,
            PlatformTransactionManager transactionManager,
            ApplicationEventPublisher eventPublisher) {
        this.payments = payments;
        this.billingObligationGateway = billingObligationGateway;
        this.contributionTargetValidator = contributionTargetValidator;
        this.collectionPersonLookup = collectionPersonLookup;
        this.currentAccount = currentAccount;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.eventPublisher = eventPublisher;
    }

    /**
     * Ghi nhận thanh toán thực nhận (L-10, BM-013, BM-016) với idempotency an toàn trước race condition.
     * Không đặt {@code @Transactional} ngoài cùng để khi va chạm {@code uq_payment_idempotency},
     * transaction bên trong rollback sạch phần cập nhật {@code paid_amount} rồi mới đọc lại bản ghi đã commit.
     */
    public RecordOutcome recordPayment(String rawIdempotencyKey, RecordPaymentRequest request) {
        // [NEED-TEAM-AGREEMENT: M13] Chỉ ACCOUNTANT (ACTIVE) được ghi nhận thanh toán
        long actorId = currentAccount.requireActive("ACCOUNTANT");
        // [NEED-TEAM-AGREEMENT: M10] Idempotency-Key truyền qua HTTP Header
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);
        return recordPaymentInternal(actorId, idempotencyKey, request);
    }

    /**
     * Ghi phiếu trong transaction đã giữ khóa trên yêu cầu QR, để cả hai cùng commit hoặc rollback.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    PaymentResponse recordPaymentForApproval(
            long actorId, String rawIdempotencyKey, RecordPaymentRequest request, Instant requestCreatedAt) {
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);
        validateRecordRequest(request);
        byte[] requestHash = PaymentRequestHasher.hash(request);
        Optional<PaymentResponse> replay = findExistingIdempotent(actorId, idempotencyKey, requestHash);
        if (replay.isPresent()) {
            return replay.get();
        }
        try {
            return persistPaymentTransaction(actorId, idempotencyKey, requestHash, request, requestCreatedAt);
        } catch (DataIntegrityViolationException ex) {
            throw paymentIntegrityConflict(ex);
        }
    }

    private RecordOutcome recordPaymentInternal(
            long actorId, String idempotencyKey, RecordPaymentRequest request) {
        validateRecordRequest(request);

        byte[] requestHash = PaymentRequestHasher.hash(request);

        Optional<PaymentResponse> replayOpt = findExistingIdempotent(actorId, idempotencyKey, requestHash);
        if (replayOpt.isPresent()) {
            return new RecordOutcome(replayOpt.get(), false);
        }

        try {
            PaymentResponse created = transactionTemplate.execute(status ->
                    persistPaymentTransaction(actorId, idempotencyKey, requestHash, request, null));
            return new RecordOutcome(created, true);
        } catch (DataIntegrityViolationException ex) {
            // An enclosing transaction may still hold the failed Hibernate session.
            if (!TransactionSynchronizationManager.isActualTransactionActive()
                    && (containsConstraint(ex, "uq_payment_idempotency")
                        || containsConstraint(ex, "uq_payment_active_bank_reference"))) {
                Optional<PaymentResponse> replay = findExistingIdempotent(actorId, idempotencyKey, requestHash);
                if (replay.isPresent()) {
                    return new RecordOutcome(replay.get(), false);
                }
            }
            throw paymentIntegrityConflict(ex);
        }
    }

    private static ConflictException paymentIntegrityConflict(DataIntegrityViolationException ex) {
        if (containsConstraint(ex, "uq_payment_active_bank_reference")) {
            return new ConflictException(CollectionErrors.BANK_REFERENCE_EXISTS,
                    "Bank transaction reference has already been recorded on an active payment");
        }
        if (containsConstraint(ex, "uq_receipt_payment_line")
                || containsConstraint(ex, "uq_receipt_payment_contribution")) {
            return new ConflictException(CollectionErrors.DUPLICATE_RECEIPT_TARGET,
                    "Duplicate receipt target in the same payment");
        }
        log.warn("Integrity constraint violation when recording payment", ex);
        return new ConflictException(CollectionErrors.PAYMENT_CONSTRAINT,
                "Payment violates system integrity constraints");
    }

    @Transactional
    public PaymentResponse voidPayment(long paymentId, VoidPaymentRequest request) {
        // [NEED-TEAM-AGREEMENT: M13] Chỉ ACCOUNTANT (ACTIVE) được VOID nhập nhầm
        long actorId = currentAccount.requireActive("ACCOUNTANT");
        PaymentEntity payment = payments.lockById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "id", paymentId));
        if (payment.getStatus() == PaymentStatus.VOIDED) {
            throw new ConflictException(
                    CollectionErrors.PAYMENT_ALREADY_VOIDED,
                    "Payment is already voided");
        }

        List<FeeAllocationCommand> feeReversals = payment.getReceipts().stream()
                .filter(r -> r.getPurposeType() == ReceiptPurposeType.FEE)
                .sorted(Comparator.comparing(ReceiptEntity::getInvoiceLineId))
                .map(r -> new FeeAllocationCommand(r.getInvoiceLineId(), r.getAmount()))
                .toList();

        if (!feeReversals.isEmpty()) {
            billingObligationGateway.reverseFeeReceipts(feeReversals);
        }

        payment.voidPayment(actorId, clock.instant(), request.reason());
        PaymentEntity saved = payments.saveAndFlush(payment);
        return toPaymentResponse(saved);
    }

    @Transactional(readOnly = true)
    public PaymentResponse get(long paymentId) {
        // [NEED-TEAM-AGREEMENT: M13] & [BLOCKED-BY-@hunganh: B6]
        // Chưa mở cho USER xem đóng góp hộ cho đến khi chốt L-12 và có HouseholdLookup phù hợp
        currentAccount.requireActiveViewer();
        PaymentEntity payment = payments.findDetailedById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "id", paymentId));
        return toPaymentResponse(payment);
    }

    @Transactional(readOnly = true)
    public PageResponse<PaymentSummaryResponse> search(
            PaymentStatus status,
            PaymentMethod paymentMethod,
            Long payerPersonId,
            Instant receivedFrom,
            Instant receivedTo,
            String paymentNumber,
            int page,
            int size) {
        // [NEED-TEAM-AGREEMENT: M13] Quyền tra cứu thanh toán: MANAGER, ACCOUNTANT
        currentAccount.requireActiveViewer();
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException(CollectionErrors.INVALID_PAGE, "Page or size is invalid");
        }
        if (isOutsideDatabaseRange(receivedFrom) || isOutsideDatabaseRange(receivedTo)) {
            throw new BusinessException(
                    CollectionErrors.INVALID_DATE_RANGE,
                    "receivedFrom and receivedTo must be between years 1000 and 9999");
        }
        if (receivedFrom != null && receivedTo != null && !receivedTo.isAfter(receivedFrom)) {
            throw new BusinessException(
                    CollectionErrors.INVALID_DATE_RANGE,
                    "receivedTo must be strictly after receivedFrom");
        }

        Specification<PaymentEntity> spec = PaymentSpecifications.matches(
                status, paymentMethod, payerPersonId, receivedFrom, receivedTo, paymentNumber);
        Page<PaymentEntity> pageResult = payments.findAll(
                spec,
                PageRequest.of(
                        page,
                        size,
                        Sort.by(Sort.Direction.DESC, "receivedAt")
                                .and(Sort.by(Sort.Direction.DESC, "id"))));

        if (pageResult.isEmpty()) {
            return new PageResponse<>(
                    List.of(),
                    pageResult.getNumber(),
                    pageResult.getSize(),
                    pageResult.getTotalElements(),
                    pageResult.getTotalPages());
        }

        List<Long> paymentIds = pageResult.getContent().stream().map(PaymentEntity::getId).toList();
        Map<Long, PaymentEntity> hydratedById = payments.findAllWithReceiptsByIdIn(paymentIds).stream()
                .collect(Collectors.toMap(PaymentEntity::getId, Function.identity()));
        List<PaymentSummaryResponse> items = pageResult.getContent().stream()
                .map(stub -> toPaymentSummary(hydratedById.getOrDefault(stub.getId(), stub)))
                .toList();

        return new PageResponse<>(
                items,
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages());
    }

    private static boolean isOutsideDatabaseRange(Instant value) {
        return value != null && (value.isBefore(MIN_DATETIME) || value.isAfter(MAX_DATETIME));
    }

    private Optional<PaymentResponse> findExistingIdempotent(
            long actorId, String idempotencyKey, byte[] requestHash) {
        return payments.findDetailedByRecordedByAccountIdAndIdempotencyKey(actorId, idempotencyKey)
                .map(existing -> {
                    if (!MessageDigest.isEqual(existing.getRequestHash(), requestHash)) {
                        throw new ConflictException(
                                CollectionErrors.IDEMPOTENCY_KEY_CONFLICT,
                                "Idempotency-Key was already used with a different request payload");
                    }
                    return toPaymentResponse(existing);
                });
    }

    private PaymentResponse persistPaymentTransaction(
            long actorId,
            String idempotencyKey,
            byte[] requestHash,
            RecordPaymentRequest request,
            Instant requestCreatedAt) {
        Instant now = clock.instant();
        Instant receivedAt = request.receivedAt() != null ? request.receivedAt() : now;
        // [NEED-TEAM-AGREEMENT: M12] Thời điểm thực nhận không được ở tương lai
        if (receivedAt.isAfter(now)) {
            throw new BusinessException(
                    CollectionErrors.INVALID_RECEIVED_AT,
                    "receivedAt cannot be in the future");
        }

        String payerNameSnapshot = resolvePayerNameSnapshot(request);
        String normalizedBankRef = normalizeBankReference(request);

        // Thứ tự khóa bắt buộc chống deadlock:
        // 1) Billing (FOR UPDATE invoice -> invoice_line theo ID tăng dần)
        // 2) Contribution (FOR SHARE contribution_campaign -> household theo ID tăng dần)
        List<FeeAllocationCommand> feeCommands = request.receipts().stream()
                .filter(r -> r.purposeType() == ReceiptPurposeType.FEE)
                .sorted(Comparator.comparing(ReceiptAllocationRequest::invoiceLineId))
                .map(r -> new FeeAllocationCommand(
                        r.invoiceLineId(),
                        r.amount().setScale(0, RoundingMode.UNNECESSARY)))
                .toList();
        List<FeeReceiptAllocation> feeAllocations = List.of();
        if (!feeCommands.isEmpty()) {
            List<FeeReceiptAllocation> allocated = billingObligationGateway.allocateFeeReceipts(feeCommands);
            if (allocated != null) {
                feeAllocations = allocated;
            }
        }

        List<ReceiptAllocationRequest> contributionItems = request.receipts().stream()
                .filter(r -> r.purposeType() == ReceiptPurposeType.CONTRIBUTION)
                .sorted(Comparator
                        .comparing(ReceiptAllocationRequest::campaignId)
                        .thenComparing(ReceiptAllocationRequest::householdId))
                .toList();
        if (!contributionItems.isEmpty()) {
            LocalDate receivedOn = LocalDate.ofInstant(receivedAt, TimeConstants.BUSINESS_ZONE);
            for (ReceiptAllocationRequest item : contributionItems) {
                if (requestCreatedAt != null) {
                    contributionTargetValidator.validateForSettlement(
                            item.campaignId(), item.householdId(), requestCreatedAt, receivedAt);
                } else {
                    contributionTargetValidator.validateForCollection(
                            item.campaignId(), item.householdId(), receivedOn);
                }
            }
        }

        LocalDate docDate = LocalDate.ofInstant(now, TimeConstants.BUSINESS_ZONE);
        // [NEED-TEAM-AGREEMENT: M9] Quy tắc sinh số chứng từ thanh toán/biên nhận
        String paymentNumber = generateDocumentNumber("PAY", docDate);
        PaymentEntity payment = new PaymentEntity(
                paymentNumber,
                request.payerPersonId(),
                payerNameSnapshot,
                request.totalAmount().setScale(0, RoundingMode.UNNECESSARY),
                request.paymentMethod(),
                normalizedBankRef,
                receivedAt,
                actorId,
                now,
                idempotencyKey,
                requestHash);

        for (ReceiptAllocationRequest item : request.receipts()) {
            String receiptNumber = generateDocumentNumber("RCP", docDate);
            BigDecimal amount = item.amount().setScale(0, RoundingMode.UNNECESSARY);
            if (item.purposeType() == ReceiptPurposeType.FEE) {
                payment.addReceipt(ReceiptEntity.forFee(receiptNumber, item.invoiceLineId(), amount));
            } else {
                payment.addReceipt(ReceiptEntity.forContribution(
                        receiptNumber, item.campaignId(), item.householdId(), amount));
            }
        }

        PaymentEntity saved = payments.saveAndFlush(payment);

        Set<Long> recipientPersonIds = new LinkedHashSet<>();
        if (saved.getPayerPersonId() != null) {
            recipientPersonIds.add(saved.getPayerPersonId());
        }
        for (FeeReceiptAllocation allocation : feeAllocations) {
            recipientPersonIds.add(allocation.billedPersonId());
        }
        if (!recipientPersonIds.isEmpty()) {
            eventPublisher.publishEvent(new PaymentRecordedNotificationEvent(
                    saved.getId(),
                    saved.getPaymentNumber(),
                    saved.getTotalAmount(),
                    saved.getPaymentMethod(),
                    Set.copyOf(recipientPersonIds)));
        }
        return toPaymentResponse(saved);
    }

    private String resolvePayerNameSnapshot(RecordPaymentRequest request) {
        if (request.payerPersonId() != null) {
            return collectionPersonLookup.resolvePayerNameSnapshot(request.payerPersonId());
        }
        return request.payerName().trim();
    }

    private static void validateRecordRequest(RecordPaymentRequest request) {
        if (request.totalAmount() == null
                || request.totalAmount().compareTo(BigDecimal.ZERO) <= 0
                || request.totalAmount().stripTrailingZeros().scale() > 0) {
            throw new BusinessException(
                    CollectionErrors.INVALID_PAYMENT_AMOUNT,
                    "totalAmount must be a positive whole VND amount");
        }
        // [NEED-TEAM-AGREEMENT: M11] Cho phép người nộp hộ là Person có sẵn hoặc nhập payerName khi vãng lai
        boolean hasPayerId = request.payerPersonId() != null && request.payerPersonId() > 0;
        boolean hasPayerName = request.payerName() != null && !request.payerName().isBlank();
        if (!hasPayerId && !hasPayerName) {
            throw new BusinessException(
                    CollectionErrors.INVALID_PAYER_INFO,
                    "Either payerPersonId or payerName is required");
        }
        if (request.payerPersonId() != null && request.payerPersonId() <= 0) {
            throw new BusinessException(
                    CollectionErrors.INVALID_PAYER_INFO,
                    "payerPersonId must be positive");
        }

        normalizeBankReference(request);

        Set<Long> seenFeeLines = new HashSet<>();
        Set<ContributionKey> seenContributions = new HashSet<>();
        BigDecimal receiptSum = BigDecimal.ZERO;

        for (ReceiptAllocationRequest item : request.receipts()) {
            if (item.amount() == null
                    || item.amount().compareTo(BigDecimal.ZERO) <= 0
                    || item.amount().stripTrailingZeros().scale() > 0) {
                throw new BusinessException(
                        CollectionErrors.INVALID_PAYMENT_AMOUNT,
                        "Each receipt amount must be a positive whole VND amount");
            }
            if (item.purposeType() == ReceiptPurposeType.FEE) {
                if (item.invoiceLineId() == null || item.invoiceLineId() <= 0
                        || item.campaignId() != null || item.householdId() != null) {
                    throw new BusinessException(
                            CollectionErrors.INVALID_RECEIPT_TARGET,
                            "FEE receipt requires positive invoiceLineId and null campaignId/householdId");
                }
                if (!seenFeeLines.add(item.invoiceLineId())) {
                    throw new BusinessException(
                            CollectionErrors.DUPLICATE_RECEIPT_TARGET,
                            "Duplicate invoiceLineId in receipts: " + item.invoiceLineId());
                }
            } else {
                if (item.invoiceLineId() != null
                        || item.campaignId() == null || item.campaignId() <= 0
                        || item.householdId() == null || item.householdId() <= 0) {
                    throw new BusinessException(
                            CollectionErrors.INVALID_RECEIPT_TARGET,
                            "CONTRIBUTION receipt requires positive campaignId/householdId and null invoiceLineId");
                }
                if (!seenContributions.add(new ContributionKey(item.campaignId(), item.householdId()))) {
                    throw new BusinessException(
                            CollectionErrors.DUPLICATE_RECEIPT_TARGET,
                            "Duplicate (campaignId, householdId) in receipts");
                }
            }
            receiptSum = receiptSum.add(item.amount());
        }

        // L-10: Tổng các receipts phải khớp chính xác tổng số tiền thực nhận trên payment
        if (receiptSum.compareTo(request.totalAmount()) != 0) {
            throw new BusinessException(
                    CollectionErrors.PAYMENT_AMOUNT_MISMATCH,
                    "Sum of receipt amounts must equal payment totalAmount");
        }
    }

    private static String normalizeBankReference(RecordPaymentRequest request) {
        String trimmed = (request.bankReference() == null || request.bankReference().isBlank())
                ? null
                : request.bankReference().trim();
        // [NEED-TEAM-AGREEMENT: M11] BANK_TRANSFER bắt buộc có bankReference; CASH không nhận bankReference
        if (request.paymentMethod() == PaymentMethod.BANK_TRANSFER && trimmed == null) {
            throw new BusinessException(
                    CollectionErrors.INVALID_BANK_REFERENCE,
                    "bankReference is required for BANK_TRANSFER");
        }
        if (request.paymentMethod() == PaymentMethod.CASH && trimmed != null) {
            throw new BusinessException(
                    CollectionErrors.INVALID_BANK_REFERENCE,
                    "bankReference is not allowed for CASH payments");
        }
        return trimmed;
    }

    private static String normalizeIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new BusinessException(
                    CollectionErrors.INVALID_IDEMPOTENCY_KEY,
                    "Idempotency-Key header is required");
        }
        String trimmed = rawKey.trim();
        if (!IDEMPOTENCY_KEY_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessException(
                    CollectionErrors.INVALID_IDEMPOTENCY_KEY,
                    "Idempotency-Key must be 1..64 printable ASCII characters without spaces");
        }
        return trimmed;
    }

    private static String generateDocumentNumber(String prefix, LocalDate businessDate) {
        byte[] bytes = new byte[4];
        RANDOM.nextBytes(bytes);
        return prefix + "-" + businessDate.format(DOC_DATE_FORMAT) + "-" + HEX.formatHex(bytes);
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

    private PaymentResponse toPaymentResponse(PaymentEntity e) {
        List<ReceiptResponse> receiptResponses = e.getReceipts().stream()
                .map(r -> new ReceiptResponse(
                        r.getId(),
                        r.getReceiptNumber(),
                        r.getPurposeType(),
                        r.getInvoiceLineId(),
                        r.getCampaignId(),
                        r.getHouseholdId(),
                        r.getAmount()))
                .toList();
        return new PaymentResponse(
                e.getId(),
                e.getPaymentNumber(),
                e.getPayerPersonId(),
                e.getPayerNameSnapshot(),
                e.getTotalAmount(),
                e.getPaymentMethod(),
                e.getBankReference(),
                e.getReceivedAt(),
                e.getRecordedByAccountId(),
                e.getRecordedAt(),
                e.getStatus(),
                e.getIdempotencyKey(),
                e.getVoidedByAccountId(),
                e.getVoidedAt(),
                e.getVoidReason(),
                e.getVersion(),
                receiptResponses);
    }

    private PaymentSummaryResponse toPaymentSummary(PaymentEntity e) {
        return new PaymentSummaryResponse(
                e.getId(),
                e.getPaymentNumber(),
                e.getPayerPersonId(),
                e.getPayerNameSnapshot(),
                e.getTotalAmount(),
                e.getPaymentMethod(),
                e.getBankReference(),
                e.getReceivedAt(),
                e.getStatus(),
                e.getReceipts().size(),
                e.getVersion());
    }

    public record RecordOutcome(PaymentResponse payment, boolean created) {}

    private record ContributionKey(long campaignId, long householdId) {}
}
