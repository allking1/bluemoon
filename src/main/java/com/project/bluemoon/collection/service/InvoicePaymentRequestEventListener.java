package com.project.bluemoon.collection.service;

import com.project.bluemoon.billing.api.InvoiceCancelledEvent;
import com.project.bluemoon.billing.api.InvoiceIssuedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Tự động tạo mã VietQR khi phát hành hóa đơn và tự hủy mã đang mở khi hóa đơn bị hủy/thay thế.
 * QR mới được tạo cùng giao dịch phát hành (mỗi căn trong lô đã có transaction REQUIRES_NEW riêng).
 * Hủy QR sau khi hóa đơn commit và nhả khóa.
 */
@Component
public class InvoicePaymentRequestEventListener {
    private final PaymentRequestService paymentRequestService;

    public InvoicePaymentRequestEventListener(PaymentRequestService paymentRequestService) {
        this.paymentRequestService = paymentRequestService;
    }

    @EventListener
    public void onInvoiceIssued(InvoiceIssuedEvent event) {
        paymentRequestService.createAutoForIssuedInvoice(event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onInvoiceCancelled(InvoiceCancelledEvent event) {
        paymentRequestService.cancelOpenForInvoice(event.invoiceId());
    }
}
