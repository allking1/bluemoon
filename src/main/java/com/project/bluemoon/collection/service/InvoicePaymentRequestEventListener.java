package com.project.bluemoon.collection.service;

import com.project.bluemoon.billing.api.InvoiceCancelledEvent;
import com.project.bluemoon.billing.api.InvoiceIssuedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Tự động tạo mã VietQR khi phát hành hóa đơn và tự hủy mã đang mở khi hóa đơn bị hủy/thay thế.
 * Chạy đồng bộ trong cùng transaction với {@code billing} để đảm bảo nhất quán dữ liệu.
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

    @EventListener
    public void onInvoiceCancelled(InvoiceCancelledEvent event) {
        paymentRequestService.cancelOpenForInvoice(event.invoiceId());
    }
}
