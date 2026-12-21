package com.project.bluemoon.billing.service;

import com.project.bluemoon.billing.entity.InvoiceEntity;
import com.project.bluemoon.billing.entity.QuantitySource;
import com.project.bluemoon.billing.repository.InvoiceLineRepository;
import com.project.bluemoon.billing.repository.InvoiceRepository;
import com.project.bluemoon.residency.api.ParkingCardAccess;
import com.project.bluemoon.residency.api.ParkingCardAccess.BillingContext;
import com.project.bluemoon.residency.api.ParkingCardAccess.ResidencePeriod;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.time.TimeConstants;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ParkingFeeAccessService {
    private final ParkingCardAccess cards;
    private final InvoiceRepository invoices;
    private final InvoiceLineRepository lines;
    private final Clock clock;

    public ParkingFeeAccessService(ParkingCardAccess cards, InvoiceRepository invoices,
                                   InvoiceLineRepository lines, Clock clock) {
        this.cards = cards;
        this.invoices = invoices;
        this.lines = lines;
        this.clock = clock;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void suspend(long cardId, String reason) {
        BillingContext context = cards.lockForAccessChange(cardId, true);
        if (!hasOverdueFees(context)) {
            throw new ConflictException("PARKING_CARD_NO_OVERDUE_FEES", "There are no overdue parking fees for this card");
        }
        cards.changeAccess(cardId, true, reason);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void resume(long cardId, String reason) {
        BillingContext context = cards.lockForAccessChange(cardId, false);
        if (hasOverdueFees(context)) {
            throw new ConflictException("PARKING_CARD_OVERDUE_FEES", "Pay all overdue parking fees before resuming this card");
        }
        cards.changeAccess(cardId, false, reason);
    }

    private boolean hasOverdueFees(BillingContext context) {
        LocalDate today = LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));
        QuantitySource source = context.motorbike() ? QuantitySource.HOUSEHOLD_MOTORBIKE : QuantitySource.HOUSEHOLD_CAR;
        List<Long> unitIds = context.residences().stream().map(ResidencePeriod::unitId).distinct().toList();
        if (unitIds.isEmpty()) {
            return false;
        }
        // Payment and reversal lock the same invoice rows before changing balances.
        List<Long> invoiceIds = invoices.lockOverdueParkingInvoices(unitIds, context.validFrom(), today, source).stream()
                .filter(invoice -> context.residences().stream()
                        .anyMatch(period -> period.covers(invoice.getUnitId(), invoice.getBillingMonth())))
                .map(InvoiceEntity::getId)
                .toList();
        return !invoiceIds.isEmpty() && lines.hasOutstandingParkingFees(invoiceIds, source);
    }
}
