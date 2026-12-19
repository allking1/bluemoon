package com.project.bluemoon.contribution.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ContributionNotificationListenerTest {

    private final NotificationPublisher publisher = mock(NotificationPublisher.class);
    private final AccountDirectory accountDirectory = mock(AccountDirectory.class);
    private final ContributionNotificationListener listener =
            new ContributionNotificationListener(publisher, accountDirectory);

    @Test
    void publishesBoundedCampaignOpenedNotificationWithInclusiveEndDateAndDedupKey() {
        when(accountDirectory.findAllActiveAccountIds()).thenReturn(List.of(10L, 20L, 30L));

        listener.onCampaignOpened(new ContributionCampaignOpenedNotificationEvent(
                42L,
                "TET-2027",
                "Quỹ Tết cho người nghèo 2027",
                "Ủng hộ các hộ gia đình có hoàn cảnh khó khăn",
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2027, 1, 15)));

        ArgumentCaptor<SystemNotificationCommand> captor = ArgumentCaptor.forClass(SystemNotificationCommand.class);
        verify(publisher).publishSystemNotification(captor.capture());

        SystemNotificationCommand cmd = captor.getValue();
        assertEquals(NotificationApiCategory.CONTRIBUTION, cmd.category());
        assertEquals(NotificationApiPriority.NORMAL, cmd.priority());
        assertEquals(List.of(10L, 20L, 30L), List.copyOf(cmd.recipientAccountIds()));
        assertEquals("CONTRIBUTION_CAMPAIGN", cmd.referenceType());
        assertEquals(42L, cmd.referenceId());
        assertEquals("CONTRIB_CAMPAIGN_OPENED:42", cmd.dedupKey());
        assertTrue(cmd.title().contains("Quỹ Tết cho người nghèo 2027"));
        assertTrue(cmd.content().contains("TET-2027"));
        assertTrue(cmd.content().contains("01/12/2026"));
        assertTrue(cmd.content().contains("14/01/2027"));
        assertFalse(cmd.content().contains("15/01/2027"));
        assertTrue(cmd.content().contains("Ủng hộ các hộ gia đình có hoàn cảnh khó khăn."));
        assertTrue(cmd.content().contains("tự nguyện"));
    }

    @Test
    void publishesUnboundedCampaignOpenedNotificationWithoutDescriptionOrEndDate() {
        when(accountDirectory.findAllActiveAccountIds()).thenReturn(List.of(11L));

        listener.onCampaignOpened(new ContributionCampaignOpenedNotificationEvent(
                43L,
                "KHUYEN-HOC",
                "Quỹ Khuyến học",
                null,
                LocalDate.of(2026, 12, 5),
                null));

        ArgumentCaptor<SystemNotificationCommand> captor = ArgumentCaptor.forClass(SystemNotificationCommand.class);
        verify(publisher).publishSystemNotification(captor.capture());

        SystemNotificationCommand cmd = captor.getValue();
        assertEquals("CONTRIB_CAMPAIGN_OPENED:43", cmd.dedupKey());
        assertTrue(cmd.content().contains("05/12/2026"));
        assertTrue(cmd.content().contains("chưa ấn định ngày kết thúc"));
        assertFalse(cmd.content().contains("Nội dung:"));
    }

    @Test
    void skipsWhenNoActiveAccountsAndNeverThrowsWhenNotificationDeliveryFails() {
        when(accountDirectory.findAllActiveAccountIds()).thenReturn(List.of());
        listener.onCampaignOpened(new ContributionCampaignOpenedNotificationEvent(
                44L,
                "EMPTY-ACC",
                "Đợt không có người nhận",
                null,
                LocalDate.of(2026, 12, 5),
                null));
        verifyNoInteractions(publisher);

        when(accountDirectory.findAllActiveAccountIds()).thenReturn(List.of(15L));
        when(publisher.publishSystemNotification(any())).thenThrow(new RuntimeException("Notification down"));
        assertDoesNotThrow(() -> listener.onCampaignOpened(new ContributionCampaignOpenedNotificationEvent(
                45L,
                "ERR-PUB",
                "Đợt lỗi gửi",
                null,
                LocalDate.of(2026, 12, 5),
                null)));

        when(accountDirectory.findAllActiveAccountIds()).thenThrow(new RuntimeException("Identity down"));
        assertDoesNotThrow(() -> listener.onCampaignOpened(new ContributionCampaignOpenedNotificationEvent(
                46L,
                "ERR-ID",
                "Đợt lỗi tra cứu",
                null,
                LocalDate.of(2026, 12, 5),
                null)));
    }
}
