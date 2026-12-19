package com.project.bluemoon.collection.service;

import com.project.bluemoon.billing.api.BillableFeeLineSnapshot;
import com.project.bluemoon.billing.api.BillingObligationGateway;
import com.project.bluemoon.billing.api.InvoiceIssuedEvent;
import com.project.bluemoon.collection.dto.request.ApprovePaymentRequestRequest;
import com.project.bluemoon.collection.dto.request.CreateCampaignPaymentRequestRequest;
import com.project.bluemoon.collection.dto.request.ReceiptAllocationRequest;
import com.project.bluemoon.collection.dto.request.RecordPaymentRequest;
import com.project.bluemoon.collection.dto.request.RejectPaymentRequestRequest;
import com.project.bluemoon.collection.dto.request.SubmitPaymentRequestRequest;
import com.project.bluemoon.collection.dto.response.BankTransferInfoResponse;
import com.project.bluemoon.collection.dto.response.PaymentRequestItemResponse;
import com.project.bluemoon.collection.dto.response.PaymentRequestResponse;
import com.project.bluemoon.collection.entity.PaymentMethod;
import com.project.bluemoon.collection.entity.PaymentRequestEntity;
import com.project.bluemoon.collection.entity.PaymentRequestItemEntity;
import com.project.bluemoon.collection.entity.PaymentRequestStatus;
import com.project.bluemoon.collection.entity.ReceiptPurposeType;
import com.project.bluemoon.collection.repository.PaymentRequestRepository;
import com.project.bluemoon.collection.repository.PaymentRequestSpecifications;
import com.project.bluemoon.contribution.api.ContributionTarget;
import com.project.bluemoon.contribution.api.ContributionTargetValidator;
import com.project.bluemoon.residency.api.ResidencyLookup;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import com.project.bluemoon.shared.time.TimeConstants;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Nghiệp vụ yêu cầu thanh toán VietQR:
 * <ul>
 *   <li>Chỉ {@code ACCOUNTANT} soạn &amp; gửi yêu cầu thanh toán (kèm TK nhận tiền, nội dung CK, lời nhắn &amp; mã VietQR) cho cư dân;
 *       chỉ {@code ACCOUNTANT} hủy/duyệt/từ chối.</li>
 *   <li>Cư dân ({@code USER}) chỉ xem các yêu cầu gửi cho chính mình và bấm xác nhận "Tôi đã chuyển khoản" ({@code SUBMIT}).</li>
 *   <li>Không ghi bảng {@code payment}/{@code receipt} hay {@code paid_amount} cho đến khi {@code ACCOUNTANT} bấm duyệt.</li>
 * </ul>
 */
@Service
public class PaymentRequestService {
    private static final String REF_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final DateTimeFormatter REF_DATE_FORMAT = DateTimeFormatter.ofPattern("yyMM");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int AUTO_INVOICE_EXPIRATION_HOURS = 720;
    private static final List<PaymentRequestStatus> OPEN_STATUSES =
            List.of(PaymentRequestStatus.PENDING, PaymentRequestStatus.SUBMITTED);

    private final PaymentRequestRepository requests;
    private final BillingObligationGateway billingObligationGateway;
    private final ContributionTargetValidator contributionTargetValidator;
    private final ResidencyLookup residencyLookup;
    private final CollectionPersonLookup collectionPersonLookup;
    private final PaymentService paymentService;
    private final PaymentRequestProperties properties;
    private final CurrentAccount currentAccount;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationEventPublisher eventPublisher;

    public PaymentRequestService(
            PaymentRequestRepository requests,
            BillingObligationGateway billingObligationGateway,
            ContributionTargetValidator contributionTargetValidator,
            ResidencyLookup residencyLookup,
            CollectionPersonLookup collectionPersonLookup,
            PaymentService paymentService,
            PaymentRequestProperties properties,
            CurrentAccount currentAccount,
            Clock clock,
            PlatformTransactionManager transactionManager,
            ApplicationEventPublisher eventPublisher) {
        this.requests = requests;
        this.billingObligationGateway = billingObligationGateway;
        this.contributionTargetValidator = contributionTargetValidator;
        this.residencyLookup = residencyLookup;
        this.collectionPersonLookup = collectionPersonLookup;
        this.paymentService = paymentService;
        this.properties = properties;
        this.currentAccount = currentAccount;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public void createAutoForIssuedInvoice(InvoiceIssuedEvent event) {
        if (event.lines() == null || event.lines().isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, TimeConstants.BUSINESS_ZONE);
        PaymentRequestEntity entity = buildAutoInvoiceRequest(
                event.issuedByAccountId(),
                event.billedPersonId(),
                event.billedPersonNameSnapshot(),
                event.invoiceNumber(),
                event.lines(),
                now,
                today);
        requests.saveAndFlush(entity);
    }

    @Transactional
    public void cancelOpenForInvoice(long invoiceId) {
        List<PaymentRequestEntity> open = requests.findOpenByInvoiceId(invoiceId, OPEN_STATUSES);
        if (open.isEmpty()) {
            return;
        }
        for (PaymentRequestEntity req : open) {
            req.cancel();
        }
        requests.saveAllAndFlush(open);
    }

    @Transactional(readOnly = true)
    public Optional<PaymentRequestResponse> getLatestForInvoice(long invoiceId) {
        CurrentAccount.ActiveAccount actor =
                currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER");
        boolean staff = actor.hasRole("MANAGER") || actor.hasRole("ACCOUNTANT");
        long billedPersonId = billingObligationGateway.getInvoiceBilledPersonId(invoiceId);
        if (!staff && (actor.personId() == null || !actor.personId().equals(billedPersonId))) {
            throw new AccessDeniedException(
                    "You do not have permission to view this invoice's payment request");
        }
        Instant now = clock.instant();
        return requests.findAllByInvoiceIdOrderByCreatedDesc(invoiceId).stream()
                .findFirst()
                .map(r -> toResponse(r, now));
    }

    @Transactional
    public PaymentRequestResponse getOrCreateForInvoice(long invoiceId) {
        CurrentAccount.ActiveAccount actor =
                currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER");
        boolean staff = actor.hasRole("MANAGER") || actor.hasRole("ACCOUNTANT");
        Long requiredPersonId = staff ? null : requirePersonId(actor);
        List<BillableFeeLineSnapshot> unpaidLines =
                billingObligationGateway.findUnpaidFeeLinesForInvoice(invoiceId, requiredPersonId);
        if (unpaidLines.isEmpty()) {
            throw new ConflictException(
                    CollectionErrors.PAYMENT_REQUEST_STATUS_INVALID,
                    "Invoice has no remaining unpaid balance");
        }

        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, TimeConstants.BUSINESS_ZONE);
        Map<Long, BigDecimal> expectedAmounts = new HashMap<>();
        for (BillableFeeLineSnapshot line : unpaidLines) {
            expectedAmounts.put(
                    line.invoiceLineId(), line.remainingAmount().setScale(0, RoundingMode.UNNECESSARY));
        }

        List<PaymentRequestEntity> open = requests.findOpenByInvoiceId(invoiceId, OPEN_STATUSES);
        List<PaymentRequestEntity> toUpdate = new ArrayList<>();
        for (PaymentRequestEntity req : open) {
            if (!req.isExpiredAt(now) && matchesFeeLinesExactly(req, expectedAmounts)) {
                if (!toUpdate.isEmpty()) {
                    requests.saveAllAndFlush(toUpdate);
                }
                return toResponse(req, now);
            }
            if (!req.isExpiredAt(now) && req.getStatus() == PaymentRequestStatus.SUBMITTED) {
                if (!toUpdate.isEmpty()) {
                    requests.saveAllAndFlush(toUpdate);
                }
                return toResponse(req, now);
            }
            if (req.isExpiredAt(now)) {
                req.expire();
                toUpdate.add(req);
            } else if (req.getStatus() == PaymentRequestStatus.PENDING) {
                req.cancel();
                toUpdate.add(req);
            }
        }
        if (!toUpdate.isEmpty()) {
            requests.saveAllAndFlush(toUpdate);
        }

        BillableFeeLineSnapshot first = unpaidLines.get(0);
        String payerNameSnapshot =
                collectionPersonLookup.resolvePayerNameSnapshot(first.billedPersonId());
        PaymentRequestEntity created = buildAutoInvoiceRequest(
                actor.accountId(),
                first.billedPersonId(),
                payerNameSnapshot,
                first.invoiceNumber(),
                unpaidLines,
                now,
                today);
        PaymentRequestEntity saved = requests.saveAndFlush(created);
        return toResponse(saved, now);
    }

    @Transactional
    public PaymentRequestResponse createForCampaign(
            long campaignId, CreateCampaignPaymentRequestRequest request) {
        CurrentAccount.ActiveAccount actor = currentAccount.requireActiveAccount("USER");
        long personId = requirePersonId(actor);
        if (request == null || request.amount() == null
                || request.amount().compareTo(BigDecimal.ZERO) <= 0
                || request.amount().stripTrailingZeros().scale() > 0) {
            throw new BusinessException(
                    CollectionErrors.INVALID_PAYMENT_AMOUNT,
                    "Contribution amount must be a positive whole VND integer");
        }
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, TimeConstants.BUSINESS_ZONE);
        long householdId = residencyLookup.findActiveHouseholdIdByPersonId(personId, today)
                .orElseThrow(() -> new BusinessException(
                        CollectionErrors.CONTRIBUTION_HOUSEHOLD_FORBIDDEN,
                        "You must belong to an active household to contribute"));
        ContributionTarget target =
                contributionTargetValidator.validateForCollection(campaignId, householdId, today);
        BigDecimal amount = request.amount().setScale(0, RoundingMode.UNNECESSARY);

        String bankBin = properties.getBankBin();
        String bankName = properties.getBankName();
        String accountNo = properties.getAccountNo();
        String accountName = properties.getAccountName();
        String referenceCode = generateUniqueReferenceCode(today);
        String transferContent = buildAutoTransferContent(referenceCode, target.campaignCode());
        String payerNameSnapshot = collectionPersonLookup.resolvePayerNameSnapshot(personId);
        int expHours = Math.max(1, properties.getExpirationHours());
        Instant expiresAt = now.plus(Duration.ofHours(expHours));
        String qrPayload = VietQrPayloadBuilder.build(
                bankBin, accountNo, amount, transferContent);

        PaymentRequestEntity entity = new PaymentRequestEntity(
                referenceCode,
                actor.accountId(),
                personId,
                payerNameSnapshot,
                amount,
                qrPayload,
                bankBin,
                bankName,
                accountNo,
                accountName,
                transferContent,
                null,
                expiresAt,
                now);
        String desc = target.campaignCode()
                + " — "
                + target.campaignName()
                + " ("
                + target.householdCode()
                + ")";
        entity.addItem(PaymentRequestItemEntity.forContribution(
                campaignId, householdId, amount, desc));
        PaymentRequestEntity saved = requests.saveAndFlush(entity);
        return toResponse(saved, now);
    }

    private PaymentRequestEntity buildAutoInvoiceRequest(
            long requesterAccountId,
            long payerPersonId,
            String payerNameSnapshot,
            String invoiceNumber,
            List<BillableFeeLineSnapshot> lines,
            Instant now,
            LocalDate today) {
        String bankBin = properties.getBankBin();
        String bankName = properties.getBankName();
        String accountNo = properties.getAccountNo();
        String accountName = properties.getAccountName();

        BigDecimal totalAmount = BigDecimal.ZERO;
        List<PaymentRequestItemEntity> items = new ArrayList<>(lines.size());
        for (BillableFeeLineSnapshot line : lines) {
            BigDecimal amount = line.remainingAmount().setScale(0, RoundingMode.UNNECESSARY);
            String desc = line.invoiceNumber() + " — " + line.descriptionSnapshot();
            items.add(PaymentRequestItemEntity.forFee(
                    line.invoiceId(), line.invoiceLineId(), amount, desc));
            totalAmount = totalAmount.add(amount);
        }

        String referenceCode = generateUniqueReferenceCode(today);
        String transferContent = buildAutoTransferContent(referenceCode, invoiceNumber);
        int expHours = Math.max(AUTO_INVOICE_EXPIRATION_HOURS, properties.getExpirationHours());
        Instant expiresAt = now.plus(Duration.ofHours(expHours));
        String qrPayload = VietQrPayloadBuilder.build(
                bankBin, accountNo, totalAmount, transferContent);

        PaymentRequestEntity entity = new PaymentRequestEntity(
                referenceCode,
                requesterAccountId,
                payerPersonId,
                payerNameSnapshot,
                totalAmount,
                qrPayload,
                bankBin,
                bankName,
                accountNo,
                accountName,
                transferContent,
                null,
                expiresAt,
                now);
        for (PaymentRequestItemEntity item : items) {
            entity.addItem(item);
        }
        return entity;
    }

    private static boolean matchesFeeLinesExactly(
            PaymentRequestEntity req, Map<Long, BigDecimal> expectedAmounts) {
        if (req.getItems().size() != expectedAmounts.size()) {
            return false;
        }
        for (PaymentRequestItemEntity item : req.getItems()) {
            if (item.getPurposeType() != ReceiptPurposeType.FEE
                    || item.getInvoiceLineId() == null) {
                return false;
            }
            BigDecimal expected = expectedAmounts.get(item.getInvoiceLineId());
            if (expected == null || expected.compareTo(item.getAmount()) != 0) {
                return false;
            }
        }
        return true;
    }

    private static String buildAutoTransferContent(String referenceCode, String code) {
        String compact = code == null ? "" : code.replace("-", "");
        String normalized = VietQrPayloadBuilder.normalizeTransferContent(
                referenceCode + " " + compact);
        return normalized.isEmpty() ? referenceCode : normalized;
    }

    @Transactional(readOnly = true)
    public PageResponse<PaymentRequestResponse> search(
            PaymentRequestStatus status,
            String referenceCode,
            Long payerPersonId,
            Long campaignId,
            int page,
            int size) {
        currentAccount.requireActiveManagerOrAccountant();
        validatePage(page, size);
        return searchInternal(status, referenceCode, payerPersonId, campaignId, page, size);
    }

    @Transactional(readOnly = true)
    public PaymentRequestResponse get(long requestId) {
        CurrentAccount.ActiveAccount actor =
                currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER");
        boolean staff = actor.hasRole("MANAGER") || actor.hasRole("ACCOUNTANT");
        PaymentRequestEntity entity = requests.findDetailedById(requestId)
                .orElseThrow(() -> notFound(requestId));
        if (!staff && (actor.personId() == null || !actor.personId().equals(entity.getPayerPersonId()))) {
            throw new ResourceNotFoundException("PaymentRequest", "id", requestId);
        }
        return toResponse(entity, clock.instant());
    }

    @Transactional
    public PaymentRequestResponse submit(long requestId, SubmitPaymentRequestRequest request) {
        CurrentAccount.ActiveAccount actor = currentAccount.requireActiveAccount("USER");
        long personId = requirePersonId(actor);
        PaymentRequestEntity entity = requests.findByIdForUpdate(requestId)
                .orElseThrow(() -> notFound(requestId));
        if (!entity.getPayerPersonId().equals(personId)) {
            throw new ResourceNotFoundException("PaymentRequest", "id", requestId);
        }
        Instant now = clock.instant();
        if (entity.isExpiredAt(now)) {
            entity.expire();
            requests.saveAndFlush(entity);
            throw new ConflictException(
                    CollectionErrors.PAYMENT_REQUEST_EXPIRED,
                    "Payment request has expired; please contact the accountant for a new QR");
        }
        if (entity.getStatus() != PaymentRequestStatus.PENDING
                && entity.getStatus() != PaymentRequestStatus.SUBMITTED) {
            throw new ConflictException(
                    CollectionErrors.PAYMENT_REQUEST_STATUS_INVALID,
                    "Only PENDING or SUBMITTED payment requests can be submitted");
        }
        entity.submit(
                request != null ? request.bankReference() : null,
                request != null ? request.note() : null,
                now);
        PaymentRequestEntity saved = requests.saveAndFlush(entity);
        eventPublisher.publishEvent(new PaymentRequestNotificationEvent(
                PaymentRequestNotificationEvent.EventType.SUBMITTED,
                saved.getId(),
                saved.getReferenceCode(),
                saved.getPayerPersonId(),
                saved.getPayerNameSnapshot(),
                saved.getTotalAmount(),
                saved.getTransferContent(),
                null));
        PaymentRequestEntity hydrated = requests.findDetailedById(saved.getId()).orElse(saved);
        return toResponse(hydrated, now);
    }

    @Transactional
    public PaymentRequestResponse cancel(long requestId) {
        currentAccount.requireActive("ACCOUNTANT");
        PaymentRequestEntity entity = requests.findByIdForUpdate(requestId)
                .orElseThrow(() -> notFound(requestId));
        if (entity.getStatus() != PaymentRequestStatus.PENDING
                && entity.getStatus() != PaymentRequestStatus.SUBMITTED) {
            throw new ConflictException(
                    CollectionErrors.PAYMENT_REQUEST_STATUS_INVALID,
                    "Only PENDING or SUBMITTED payment requests can be cancelled");
        }
        entity.cancel();
        PaymentRequestEntity saved = requests.saveAndFlush(entity);
        PaymentRequestEntity hydrated = requests.findDetailedById(saved.getId()).orElse(saved);
        return toResponse(hydrated, clock.instant());
    }

    /**
     * Kế toán duyệt yêu cầu thanh toán: KHÔNG đặt {@code @Transactional} ngoài cùng để
     * {@link PaymentService#recordPaymentForApproval} tự quản lý transaction ghi thu & khóa chống deadlock.
     */
    public PaymentRequestResponse approve(long requestId, ApprovePaymentRequestRequest request) {
        long actorId = currentAccount.requireActive("ACCOUNTANT");
        Instant now = clock.instant();

        ApprovalDraft draft = transactionTemplate.execute(status -> {
            PaymentRequestEntity entity = requests.findDetailedById(requestId)
                    .orElseThrow(() -> notFound(requestId));
            if (entity.getStatus() == PaymentRequestStatus.APPROVED) {
                return ApprovalDraft.alreadyApproved(toResponse(entity, now));
            }
            if (entity.getStatus() != PaymentRequestStatus.PENDING
                    && entity.getStatus() != PaymentRequestStatus.SUBMITTED) {
                throw new ConflictException(
                        CollectionErrors.PAYMENT_REQUEST_STATUS_INVALID,
                        "Only PENDING or SUBMITTED payment requests can be approved");
            }

            String bankRef = firstNonBlank(
                    request != null ? request.bankReference() : null,
                    entity.getResidentBankRef(),
                    entity.getReferenceCode());
            Instant receivedAt = (request != null && request.receivedAt() != null)
                    ? request.receivedAt()
                    : now;

            List<ReceiptAllocationRequest> receipts = entity.getItems().stream()
                    .map(item -> new ReceiptAllocationRequest(
                            item.getPurposeType(),
                            item.getInvoiceLineId(),
                            item.getCampaignId(),
                            item.getHouseholdId(),
                            item.getAmount()))
                    .toList();

            RecordPaymentRequest recordRequest = new RecordPaymentRequest(
                    entity.getPayerPersonId(),
                    null,
                    entity.getTotalAmount(),
                    PaymentMethod.BANK_TRANSFER,
                    bankRef,
                    receivedAt,
                    receipts);
            return ApprovalDraft.toRecord(entity.getReferenceCode(), recordRequest, entity.getCreatedAt());
        });

        if (draft.existingResponse() != null) {
            return draft.existingResponse();
        }

        String idempotencyKey = "PR-" + draft.referenceCode();
        PaymentService.RecordOutcome outcome =
                paymentService.recordPaymentForApproval(
                        actorId, idempotencyKey, draft.recordRequest(), draft.requestCreatedAt());

        return transactionTemplate.execute(status -> {
            PaymentRequestEntity locked = requests.findByIdForUpdate(requestId)
                    .orElseThrow(() -> notFound(requestId));
            if (locked.getStatus() == PaymentRequestStatus.APPROVED) {
                PaymentRequestEntity hydrated = requests.findDetailedById(requestId).orElse(locked);
                return toResponse(hydrated, clock.instant());
            }
            locked.approve(
                    actorId,
                    outcome.payment().id(),
                    request != null ? request.note() : null,
                    clock.instant());
            PaymentRequestEntity saved = requests.saveAndFlush(locked);
            PaymentRequestEntity hydrated = requests.findDetailedById(saved.getId()).orElse(saved);
            return toResponse(hydrated, clock.instant());
        });
    }

    @Transactional
    public PaymentRequestResponse reject(long requestId, RejectPaymentRequestRequest request) {
        long actorId = currentAccount.requireActive("ACCOUNTANT");
        PaymentRequestEntity entity = requests.findByIdForUpdate(requestId)
                .orElseThrow(() -> notFound(requestId));
        if (entity.getStatus() != PaymentRequestStatus.PENDING
                && entity.getStatus() != PaymentRequestStatus.SUBMITTED) {
            throw new ConflictException(
                    CollectionErrors.PAYMENT_REQUEST_STATUS_INVALID,
                    "Only PENDING or SUBMITTED payment requests can be rejected");
        }
        Instant now = clock.instant();
        entity.reject(actorId, request.reason(), now);
        PaymentRequestEntity saved = requests.saveAndFlush(entity);
        eventPublisher.publishEvent(new PaymentRequestNotificationEvent(
                PaymentRequestNotificationEvent.EventType.REJECTED,
                saved.getId(),
                saved.getReferenceCode(),
                saved.getPayerPersonId(),
                saved.getPayerNameSnapshot(),
                saved.getTotalAmount(),
                saved.getTransferContent(),
                saved.getReviewReason()));
        PaymentRequestEntity hydrated = requests.findDetailedById(saved.getId()).orElse(saved);
        return toResponse(hydrated, now);
    }

    private PageResponse<PaymentRequestResponse> searchInternal(
            PaymentRequestStatus status,
            String referenceCode,
            Long payerPersonId,
            Long campaignId,
            int page,
            int size) {
        Instant now = clock.instant();
        Specification<PaymentRequestEntity> spec =
                PaymentRequestSpecifications.matches(status, referenceCode, payerPersonId, campaignId);
        Page<PaymentRequestEntity> pageResult = requests.findAll(
                spec,
                PageRequest.of(
                        page,
                        size,
                        Sort.by(Sort.Direction.DESC, "createdAt")
                                .and(Sort.by(Sort.Direction.DESC, "id"))));
        if (pageResult.isEmpty()) {
            return new PageResponse<>(
                    List.of(),
                    pageResult.getNumber(),
                    pageResult.getSize(),
                    pageResult.getTotalElements(),
                    pageResult.getTotalPages());
        }
        List<Long> ids = pageResult.getContent().stream().map(PaymentRequestEntity::getId).toList();
        Map<Long, PaymentRequestEntity> hydratedById = requests.findAllWithItemsByIdIn(ids).stream()
                .collect(Collectors.toMap(PaymentRequestEntity::getId, Function.identity()));
        List<PaymentRequestResponse> items = pageResult.getContent().stream()
                .map(stub -> toResponse(hydratedById.getOrDefault(stub.getId(), stub), now))
                .toList();
        return new PageResponse<>(
                items,
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages());
    }

    private String generateUniqueReferenceCode(LocalDate today) {
        String ym = today.format(REF_DATE_FORMAT);
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder suffix = new StringBuilder(6);
            for (int i = 0; i < 6; i++) {
                suffix.append(REF_ALPHABET.charAt(RANDOM.nextInt(REF_ALPHABET.length())));
            }
            String candidate = "BM" + ym + suffix;
            if (!requests.existsByReferenceCode(candidate)) {
                return candidate;
            }
        }
        throw new ConflictException(
                CollectionErrors.PAYMENT_REQUEST_CONFLICT,
                "Could not generate unique payment reference code");
    }

    private static long requirePersonId(CurrentAccount.ActiveAccount actor) {
        if (actor.personId() == null) {
            throw new AccessDeniedException("Verified person profile is required");
        }
        return actor.personId();
    }

    private static void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException(CollectionErrors.INVALID_PAGE, "Page or size is invalid");
        }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private static ResourceNotFoundException notFound(long id) {
        return new ResourceNotFoundException("PaymentRequest", "id", id);
    }

    private static PaymentRequestResponse toResponse(PaymentRequestEntity e, Instant now) {
        PaymentRequestStatus effectiveStatus =
                e.isExpiredAt(now) ? PaymentRequestStatus.EXPIRED : e.getStatus();
        List<PaymentRequestItemResponse> itemResponses = e.getItems().stream()
                .map(i -> new PaymentRequestItemResponse(
                        i.getId(),
                        i.getPurposeType(),
                        i.getInvoiceId(),
                        i.getInvoiceLineId(),
                        i.getCampaignId(),
                        i.getHouseholdId(),
                        i.getAmount(),
                        i.getDescriptionSnapshot()))
                .toList();
        return new PaymentRequestResponse(
                e.getId(),
                e.getReferenceCode(),
                e.getRequesterAccountId(),
                e.getPayerPersonId(),
                e.getPayerNameSnapshot(),
                e.getTotalAmount(),
                effectiveStatus,
                e.getQrPayload(),
                new BankTransferInfoResponse(
                        e.getBankBin(),
                        e.getBankName(),
                        e.getBankAccountNo(),
                        e.getBankAccountName()),
                e.getTransferContent(),
                e.getAccountantMessage(),
                e.getResidentBankRef(),
                e.getResidentNote(),
                e.getExpiresAt(),
                e.getCreatedAt(),
                e.getSubmittedAt(),
                e.getReviewedByAccountId(),
                e.getReviewedAt(),
                e.getReviewReason(),
                e.getApprovedPaymentId(),
                e.getVersion(),
                itemResponses);
    }

    private record ApprovalDraft(
            PaymentRequestResponse existingResponse,
            String referenceCode,
            RecordPaymentRequest recordRequest,
            Instant requestCreatedAt) {
        static ApprovalDraft alreadyApproved(PaymentRequestResponse response) {
            return new ApprovalDraft(response, null, null, null);
        }

        static ApprovalDraft toRecord(
                String referenceCode, RecordPaymentRequest recordRequest, Instant requestCreatedAt) {
            return new ApprovalDraft(null, referenceCode, recordRequest, requestCreatedAt);
        }
    }
}
