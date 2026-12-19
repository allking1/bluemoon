package com.project.bluemoon.collection.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.project.bluemoon.collection.entity.PaymentMethod;
import com.project.bluemoon.identity.api.AccountDirectory;
import com.project.bluemoon.notification.api.NotificationApiCategory;
import com.project.bluemoon.notification.api.NotificationApiPriority;
import com.project.bluemoon.notification.api.NotificationPublisher;
import com.project.bluemoon.notification.api.SystemNotificationCommand;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CollectionNotificationListenerTest {
    private final NotificationPublisher publisher = mock(NotificationPublisher.class);
    private final AccountDirectory accountDirectory = mock(AccountDirectory.class);
    private final CollectionNotificationListener listener =
            new CollectionNotificationListener(publisher, accountDirectory);

    @Test
    void publishesPaymentNotificationWithDeduplicatedActiveAccountsAndDedupKey() {
        Map<Long, Long> mapped = new LinkedHashMap<>();
        mapped.put(501L, 88L);
        mapped.put(602L, 88L);
        mapped.put(603L, 99L);
        when(accountDirectory.findActiveAccountIdsByPersonIds(Set.of(501L, 602L, 603L)))
                .thenReturn(mapped);

        listener.onPaymentRecorded(new PaymentRecordedNotificationEvent(
                42L,
                "PAY-20261202-ABCD1234",
                new BigDecimal("350000"),
                PaymentMethod.BANK_TRANSFER,
                Set.of(501L, 602L, 603L)));

        ArgumentCaptor<SystemNotificationCommand> captor =
                ArgumentCaptor.forClass(SystemNotificationCommand.class);
        verify(publisher).publishSystemNotification(captor.capture());

        SystemNotificationCommand cmd = captor.getValue();
        assertEquals(NotificationApiCategory.PAYMENT, cmd.category());
        assertEquals(NotificationApiPriority.NORMAL, cmd.priority());
        assertEquals(Set.of(88L, 99L), Set.copyOf(cmd.recipientAccountIds()));
        assertEquals(2, cmd.recipientAccountIds().size());
        assertEquals("PAYMENT", cmd.referenceType());
        assertEquals(42L, cmd.referenceId());
        assertEquals("PAYMENT_RECORDED:42", cmd.dedupKey());
        assertTrue(cmd.content().contains("PAY-20261202-ABCD1234"));
        assertTrue(cmd.content().contains("Chuyển khoản"));
    }

    @Test
    void skipsWhenNoRecipientsOrActiveAccountsAndSwallowsPublisherErrors() {
        listener.onPaymentRecorded(new PaymentRecordedNotificationEvent(
                43L, "PAY-20261202-0001", new BigDecimal("100000"), PaymentMethod.CASH, Set.of()));
        verifyNoInteractions(accountDirectory, publisher);

        when(accountDirectory.findActiveAccountIdsByPersonIds(Set.of(501L))).thenReturn(Map.of());
        listener.onPaymentRecorded(new PaymentRecordedNotificationEvent(
                44L, "PAY-20261202-0002", new BigDecimal("100000"), PaymentMethod.CASH, Set.of(501L)));
        verifyNoInteractions(publisher);

        when(accountDirectory.findActiveAccountIdsByPersonIds(Set.of(502L)))
                .thenReturn(Map.of(502L, 77L));
        when(publisher.publishSystemNotification(any()))
                .thenThrow(new RuntimeException("Notification service unavailable"));
        assertDoesNotThrow(() -> listener.onPaymentRecorded(new PaymentRecordedNotificationEvent(
                45L, "PAY-20261202-0003", new BigDecimal("150000"), PaymentMethod.CASH, Set.of(502L))));
    }
}
