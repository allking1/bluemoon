package com.project.bluemoon.billing.api;

import java.util.List;

public record InvoiceIssuedEvent(
        long invoiceId,
        String invoiceNumber,
        long billedPersonId,
        String billedPersonNameSnapshot,
        long issuedByAccountId,
        List<BillableFeeLineSnapshot> lines) {}
