package com.project.bluemoon.billing.api;

import com.project.bluemoon.billing.service.InvoiceService;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class BillingObligationGatewayImpl implements BillingObligationGateway {
    private final InvoiceService invoiceService;

    BillingObligationGatewayImpl(InvoiceService invoiceService) {
        this.invoiceService = invoiceService;
    }

    @Override
    public List<FeeReceiptAllocation> allocateFeeReceipts(List<FeeAllocationCommand> commands) {
        return invoiceService.allocateFeeReceipts(commands);
    }

    @Override
    public void reverseFeeReceipts(List<FeeAllocationCommand> commands) {
        invoiceService.reverseFeeReceipts(commands);
    }

    @Override
    public long getInvoiceBilledPersonId(long invoiceId) {
        return invoiceService.getInvoiceBilledPersonId(invoiceId);
    }

    @Override
    public List<BillableFeeLineSnapshot> findUnpaidFeeLinesForInvoice(
            long invoiceId, Long requiredBilledPersonId) {
        return invoiceService.findUnpaidFeeLinesForInvoice(invoiceId, requiredBilledPersonId);
    }
}