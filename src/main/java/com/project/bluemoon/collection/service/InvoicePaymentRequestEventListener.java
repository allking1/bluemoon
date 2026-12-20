package com.project.bluemoon.collection.service;

import com.project.bluemoon.billing.api.InvoiceCancelledEvent;
import com.project.bluemoon.billing.api.InvoiceIssuedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Tự động tạo mã VietQR khi phát hành hóa đơn và tự hủy mã đang mở khi hóa đơn bị hủy/thay thế.
 * Cả tạo và hủy QR đều chạy sau khi giao dịch hóa đơn commit để lỗi QR không rollback nghiệp vụ phát hành hóa đơn.
 */
@Component
public class InvoicePaymentRequestEventListener {
    private static final Logger log = LoggerFactory.getLogger(InvoicePaymentRequestEventListener.class);
    private final PaymentRequestService paymentRequestService;

    public InvoicePaymentRequestEventListener(PaymentRequestService paymentRequestService) {
        this.paymentRequestService = paymentRequestService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onInvoiceIssued(InvoiceIssuedEvent event) {
        try {
            paymentRequestService.createAutoForIssuedInvoice(event);
        } catch (RuntimeException ex) {
            log.warn("Failed to auto-create VietQR payment request for issued invoice {}", event.invoiceId(), ex);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onInvoiceCancelled(InvoiceCancelledEvent event) {
        paymentRequestService.cancelOpenForInvoice(event.invoiceId());
    }
}
