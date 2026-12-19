package com.project.bluemoon.collection.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.project.bluemoon.billing.api.BillingObligationGateway;
import com.project.bluemoon.billing.api.FeeAllocationCommand;
import com.project.bluemoon.billing.api.FeeReceiptAllocation;
import com.project.bluemoon.collection.dto.request.ReceiptAllocationRequest;
import com.project.bluemoon.collection.dto.request.RecordPaymentRequest;
import com.project.bluemoon.collection.dto.request.VoidPaymentRequest;
import com.project.bluemoon.collection.dto.response.PaymentResponse;
import com.project.bluemoon.collection.entity.PaymentEntity;
import com.project.bluemoon.collection.entity.PaymentMethod;
import com.project.bluemoon.collection.entity.PaymentStatus;
import com.project.bluemoon.collection.entity.ReceiptEntity;
import com.project.bluemoon.collection.entity.ReceiptPurposeType;
import com.project.bluemoon.collection.repository.PaymentRepository;
import com.project.bluemoon.contribution.api.ContributionCampaignStatus;
import com.project.bluemoon.contribution.api.ContributionTarget;
import com.project.bluemoon.contribution.api.ContributionTargetValidator;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

class PaymentServiceTest {
    // 2026-12-01T18:00:00Z = 2026-12-02 01:00:00 tại Asia/Ho_Chi_Minh (dùng kiểm tra quy đổi receivedOn)
    private static final Instant CLOCK_NOW = Instant.parse("2026-12-02T01:00:00Z");

    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final BillingObligationGateway billingObligationGateway = mock(BillingObligationGateway.class);
    private final ContributionTargetValidator contributionTargetValidator = mock(ContributionTargetValidator.class);
    private final CollectionPersonLookup collectionPersonLookup = mock(CollectionPersonLookup.class);
    private final CurrentAccount currentAccount = mock(CurrentAccount.class);
    private final Clock clock = Clock.fixed(CLOCK_NOW, ZoneOffset.UTC);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);

    private final PaymentService service = new PaymentService(
            payments,
            billingObligationGateway,
            contributionTargetValidator,
            collectionPersonLookup,
            currentAccount,
            clock,
            noopTxManager(),
            eventPublisher);

    @Test
    void recordMixedPaymentLocksBillingBeforeContributionAndConvertsReceivedOnToVnZone() {
        when(currentAccount.requireActive("ACCOUNTANT")).thenReturn(9L);
        when(payments.findDetailedByRecordedByAccountIdAndIdempotencyKey(9L, "idem-mix-1"))
                .thenReturn(Optional.empty());
        when(collectionPersonLookup.resolvePayerNameSnapshot(501L)).thenReturn("Nguyen Van A");

        Instant receivedUtc = Instant.parse("2026-12-01T18:00:00Z");
        LocalDate expectedVnDate = LocalDate.of(2026, 12, 2);
        when(contributionTargetValidator.validateForCollection(7L, 30L, expectedVnDate))
                .thenReturn(new ContributionTarget(
                        7L, "TET2027", "Quỹ Tết", LocalDate.of(2026, 12, 1), null,
                        ContributionCampaignStatus.OPEN, 30L, "H-30",
                        LocalDate.of(2026, 1, 1), null, expectedVnDate));
        when(billingObligationGateway.allocateFeeReceipts(
                List.of(new FeeAllocationCommand(101L, new BigDecimal("200000")))))
                .thenReturn(List.of(new FeeReceiptAllocation(
                        11L, "INV-202612-A101-R1", 101L, 602L, 1L, "A101",
                        YearMonth.of(2026, 12), "Phí quản lý",
                        new BigDecimal("200000"), BigDecimal.ZERO)));
        stubSavePaymentWithGeneratedIds();

        RecordPaymentRequest request = new RecordPaymentRequest(
                501L,
                null,
                new BigDecimal("350000"),
                PaymentMethod.BANK_TRANSFER,
                "VCB-REF-001",
                receivedUtc,
                List.of(
                        new ReceiptAllocationRequest(
                                ReceiptPurposeType.FEE, 101L, null, null, new BigDecimal("200000")),
                        new ReceiptAllocationRequest(
                                ReceiptPurposeType.CONTRIBUTION, null, 7L, 30L, new BigDecimal("150000"))));

        PaymentService.RecordOutcome outcome = service.recordPayment("  idem-mix-1 ", request);

        assertTrue(outcome.created());
        assertEquals(PaymentStatus.POSTED, outcome.payment().status());
        assertEquals("Nguyen Van A", outcome.payment().payerNameSnapshot());
        assertEquals(2, outcome.payment().receipts().size());

        // Bắt buộc khóa billing TRƯỚC rồi mới kiểm tra contribution (chống deadlock)
        InOrder order = inOrder(billingObligationGateway, contributionTargetValidator);
        order.verify(billingObligationGateway)
                .allocateFeeReceipts(List.of(new FeeAllocationCommand(101L, new BigDecimal("200000"))));
        order.verify(contributionTargetValidator)
                .validateForCollection(eq(7L), eq(30L), eq(expectedVnDate));

        ArgumentCaptor<PaymentRecordedNotificationEvent> eventCaptor =
                ArgumentCaptor.forClass(PaymentRecordedNotificationEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        PaymentRecordedNotificationEvent event = eventCaptor.getValue();
        assertEquals(Set.of(501L, 602L), event.recipientPersonIds());
        assertEquals(new BigDecimal("350000"), event.totalAmount());
        assertEquals(PaymentMethod.BANK_TRANSFER, event.paymentMethod());
    }

    @Test
    void idempotencyReplayReturnsExistingAndDifferentPayloadThrowsConflict() {
        when(currentAccount.requireActive("ACCOUNTANT")).thenReturn(9L);

        RecordPaymentRequest request = new RecordPaymentRequest(
                null,
                "Khach Vang Lai",
                new BigDecimal("100000"),
                PaymentMethod.CASH,
                null,
                Instant.parse("2026-12-01T10:00:00Z"),
                List.of(new ReceiptAllocationRequest(
                        ReceiptPurposeType.FEE, 101L, null, null, new BigDecimal("100000"))));

        byte[] matchingHash = PaymentRequestHasher.hash(request);
        PaymentEntity existing = new PaymentEntity(
                "PAY-20261202-AAAABBBB",
                null,
                "Khach Vang Lai",
                new BigDecimal("100000"),
                PaymentMethod.CASH,
                null,
                Instant.parse("2026-12-01T10:00:00Z"),
                9L,
                CLOCK_NOW,
                "idem-cash-1",
                matchingHash);
        ReflectionTestUtils.setField(existing, "id", 88L);
        ReflectionTestUtils.setField(existing, "version", 0L);

        when(payments.findDetailedByRecordedByAccountIdAndIdempotencyKey(9L, "idem-cash-1"))
                .thenReturn(Optional.of(existing));

        PaymentService.RecordOutcome replay = service.recordPayment("idem-cash-1", request);
        assertFalse(replay.created());
        assertEquals(88L, replay.payment().id());
        verifyNoInteractions(billingObligationGateway, contributionTargetValidator, eventPublisher);

        RecordPaymentRequest altered = new RecordPaymentRequest(
                null,
                "Khach Vang Lai",
                new BigDecimal("150000"),
                PaymentMethod.CASH,
                null,
                Instant.parse("2026-12-01T10:00:00Z"),
                List.of(new ReceiptAllocationRequest(
                        ReceiptPurposeType.FEE, 101L, null, null, new BigDecimal("150000"))));

        ConflictException conflict = assertThrows(
                ConflictException.class,
                () -> service.recordPayment("idem-cash-1", altered));
        assertEquals(CollectionErrors.IDEMPOTENCY_KEY_CONFLICT, conflict.getCode());
    }

    @Test
    void recordPaymentValidatesIdempotencyAmountBankReferenceAndFutureTime() {
        when(currentAccount.requireActive("ACCOUNTANT")).thenReturn(9L);

        RecordPaymentRequest validCash = new RecordPaymentRequest(
                null,
                "Nguyen Van B",
                new BigDecimal("100000"),
                PaymentMethod.CASH,
                null,
                null,
                List.of(new ReceiptAllocationRequest(
                        ReceiptPurposeType.FEE, 101L, null, null, new BigDecimal("100000"))));

        BusinessException missingKey = assertThrows(
                BusinessException.class,
                () -> service.recordPayment("   ", validCash));
        assertEquals(CollectionErrors.INVALID_IDEMPOTENCY_KEY, missingKey.getCode());

        RecordPaymentRequest mismatchSum = new RecordPaymentRequest(
                null,
                "Nguyen Van B",
                new BigDecimal("200000"),
                PaymentMethod.CASH,
                null,
                null,
                List.of(new ReceiptAllocationRequest(
                        ReceiptPurposeType.FEE, 101L, null, null, new BigDecimal("100000"))));
        BusinessException mismatchEx = assertThrows(
                BusinessException.class,
                () -> service.recordPayment("k-1", mismatchSum));
        assertEquals(CollectionErrors.PAYMENT_AMOUNT_MISMATCH, mismatchEx.getCode());

        RecordPaymentRequest cashWithRef = new RecordPaymentRequest(
                null,
                "Nguyen Van B",
                new BigDecimal("100000"),
                PaymentMethod.CASH,
                "REF-NOT-ALLOWED",
                null,
                List.of(new ReceiptAllocationRequest(
                        ReceiptPurposeType.FEE, 101L, null, null, new BigDecimal("100000"))));
        BusinessException cashRefEx = assertThrows(
                BusinessException.class,
                () -> service.recordPayment("k-2", cashWithRef));
        assertEquals(CollectionErrors.INVALID_BANK_REFERENCE, cashRefEx.getCode());

        RecordPaymentRequest bankMissingRef = new RecordPaymentRequest(
                null,
                "Nguyen Van B",
                new BigDecimal("100000"),
                PaymentMethod.BANK_TRANSFER,
                "   ",
                null,
                List.of(new ReceiptAllocationRequest(
                        ReceiptPurposeType.FEE, 101L, null, null, new BigDecimal("100000"))));
        BusinessException bankRefEx = assertThrows(
                BusinessException.class,
                () -> service.recordPayment("k-3", bankMissingRef));
        assertEquals(CollectionErrors.INVALID_BANK_REFERENCE, bankRefEx.getCode());

        RecordPaymentRequest futurePayment = new RecordPaymentRequest(
                null,
                "Nguyen Van B",
                new BigDecimal("100000"),
                PaymentMethod.CASH,
                null,
                CLOCK_NOW.plusSeconds(60),
                List.of(new ReceiptAllocationRequest(
                        ReceiptPurposeType.FEE, 101L, null, null, new BigDecimal("100000"))));
        when(payments.findDetailedByRecordedByAccountIdAndIdempotencyKey(9L, "k-4"))
                .thenReturn(Optional.empty());
        BusinessException futureEx = assertThrows(
                BusinessException.class,
                () -> service.recordPayment("k-4", futurePayment));
        assertEquals(CollectionErrors.INVALID_RECEIVED_AT, futureEx.getCode());
    }

    @Test
    void voidPaymentReversesFeeAllocationsAndRejectsDuplicateVoid() {
        when(currentAccount.requireActive("ACCOUNTANT")).thenReturn(9L);

        PaymentEntity posted = new PaymentEntity(
                "PAY-20261202-11223344",
                501L,
                "Nguyen Van A",
                new BigDecimal("300000"),
                PaymentMethod.CASH,
                null,
                CLOCK_NOW.minusSeconds(300),
                9L,
                CLOCK_NOW.minusSeconds(300),
                "idem-v-1",
                new byte[32]);
        ReflectionTestUtils.setField(posted, "id", 77L);
        ReflectionTestUtils.setField(posted, "version", 0L);
        posted.addReceipt(ReceiptEntity.forFee("RCP-1", 205L, new BigDecimal("200000")));
        posted.addReceipt(ReceiptEntity.forContribution("RCP-2", 7L, 30L, new BigDecimal("100000")));

        when(payments.lockById(77L)).thenReturn(Optional.of(posted));
        when(payments.saveAndFlush(posted)).thenReturn(posted);

        PaymentResponse voided = service.voidPayment(77L, new VoidPaymentRequest("Nhập nhầm số tiền"));
        assertEquals(PaymentStatus.VOIDED, voided.status());
        assertEquals(9L, voided.voidedByAccountId());
        verify(billingObligationGateway)
                .reverseFeeReceipts(List.of(new FeeAllocationCommand(205L, new BigDecimal("200000"))));

        ConflictException secondVoid = assertThrows(
                ConflictException.class,
                () -> service.voidPayment(77L, new VoidPaymentRequest("Thử lại")));
        assertEquals(CollectionErrors.PAYMENT_ALREADY_VOIDED, secondVoid.getCode());
        verify(payments, never()).delete(any(PaymentEntity.class));
    }

    private void stubSavePaymentWithGeneratedIds() {
        AtomicLong paySeq = new AtomicLong(10L);
        AtomicLong rcpSeq = new AtomicLong(100L);
        when(payments.saveAndFlush(any(PaymentEntity.class))).thenAnswer(inv -> {
            PaymentEntity p = inv.getArgument(0);
            if (p.getId() == null) {
                ReflectionTestUtils.setField(p, "id", paySeq.getAndIncrement());
                ReflectionTestUtils.setField(p, "version", 0L);
            }
            for (ReceiptEntity r : p.getReceipts()) {
                if (r.getId() == null) {
                    ReflectionTestUtils.setField(r, "id", rcpSeq.getAndIncrement());
                }
            }
            return p;
        });
    }

    private static PlatformTransactionManager noopTxManager() {
        return new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {}

            @Override
            public void rollback(TransactionStatus status) {}
        };
    }
}
