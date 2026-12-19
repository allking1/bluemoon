package com.project.bluemoon.billing.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.project.bluemoon.identity.api.AccountDirectory;
import com.project.bluemoon.notification.api.NotificationApiCategory;
import com.project.bluemoon.notification.api.NotificationApiPriority;
import com.project.bluemoon.notification.api.NotificationPublisher;
import com.project.bluemoon.notification.api.SystemNotificationCommand;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class BillingNotificationListenerTest {
    private final NotificationPublisher publisher = mock(NotificationPublisher.class);
    private final AccountDirectory accountDirectory = mock(AccountDirectory.class);
    private final BillingNotificationListener listener =
            new BillingNotificationListener(publisher, accountDirectory);

    @Test
    void publishesBillingNotificationWithDedupKeyWhenActiveAccountExists() {
        when(accountDirectory.findActiveAccountIdsByPersonIds(List.of(501L)))
                .thenReturn(Map.of(501L, 88L));

        listener.onInvoiceIssued(new InvoiceIssuedNotificationEvent(
                10L, "INV-202606-A101-R1", "A101", YearMonth.of(2026, 6),
                LocalDate.of(2026, 6, 25), 501L, new BigDecimal("491453")));

        ArgumentCaptor<SystemNotificationCommand> captor = ArgumentCaptor.forClass(SystemNotificationCommand.class);
        verify(publisher).publishSystemNotification(captor.capture());

        SystemNotificationCommand cmd = captor.getValue();
        assertEquals(NotificationApiCategory.BILLING, cmd.category());
        assertEquals(NotificationApiPriority.IMPORTANT, cmd.priority());
        assertEquals(List.of(88L), List.copyOf(cmd.recipientAccountIds()));
        assertEquals("INVOICE", cmd.referenceType());
        assertEquals(10L, cmd.referenceId());
        assertEquals("INVOICE_ISSUED:10", cmd.dedupKey());
        assertTrue(cmd.content().contains("INV-202606-A101-R1"));
        assertTrue(cmd.content().contains("25/06/2026"));
    }

    @Test
    void skipsAndNeverThrowsWhenNoActiveAccountOrPublisherFails() {
        when(accountDirectory.findActiveAccountIdsByPersonIds(List.of(501L))).thenReturn(Map.of());
        listener.onInvoiceIssued(new InvoiceIssuedNotificationEvent(
                11L, "INV-202606-A102-R1", "A102", YearMonth.of(2026, 6),
                LocalDate.of(2026, 6, 25), 501L, new BigDecimal("300000")));
        verifyNoInteractions(publisher);

        when(accountDirectory.findActiveAccountIdsByPersonIds(List.of(502L)))
                .thenReturn(Map.of(502L, 89L));
        when(publisher.publishSystemNotification(any())).thenThrow(new RuntimeException("Notification down"));
        assertDoesNotThrow(() -> listener.onInvoiceIssued(new InvoiceIssuedNotificationEvent(
                12L, "INV-202606-A103-R1", "A103", YearMonth.of(2026, 6),
                LocalDate.of(2026, 6, 25), 502L, new BigDecimal("300000"))));
    }
}