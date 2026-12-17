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
}