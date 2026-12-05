package com.project.bluemoon.notification.service;

import com.project.bluemoon.identity.api.AccountDirectory;
import com.project.bluemoon.notification.entity.NotificationTargetType;
import com.project.bluemoon.notification.entity.NotificationUnitAudience;
import com.project.bluemoon.property.api.UnitLookup;
import com.project.bluemoon.residency.api.ResidencyLookup;
import com.project.bluemoon.shared.time.TimeConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationRecipientResolverTest {

    // 2026-12-05T18:00:00Z = 2026-12-06T01:00:00+07:00 (Asia/Ho_Chi_Minh là ngày 2026-12-06)
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-12-05T18:00:00Z"), TimeConstants.BUSINESS_ZONE);
    private static final LocalDate EXPECTED_BUSINESS_DATE = LocalDate.of(2026, 12, 6);

    @Mock
    private AccountDirectory accountDirectory;

    @Mock
    private UnitLookup unitLookup;

    @Mock
    private ResidencyLookup residencyLookup;

    private NotificationRecipientResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new NotificationRecipientResolver(accountDirectory, unitLookup, residencyLookup, FIXED_CLOCK);
    }

    @Test
    @DisplayName("BY_FLOOR kết hợp cư dân và chủ/người chịu phí khi chọn ALL_RELATED và loại trùng")
    void resolveByFloor_allRelated_combinesAndDeduplicates() {
        when(unitLookup.findActiveUnitIdsByFloors(List.of(5))).thenReturn(List.of(10L, 11L));
        when(residencyLookup.findActiveResidentPersonIdsByUnitIds(List.of(10L, 11L), EXPECTED_BUSINESS_DATE))
                .thenReturn(Set.of(100L, 101L));
        when(unitLookup.findActiveOwnerAndBillingPersonIdsByUnitIds(List.of(10L, 11L), EXPECTED_BUSINESS_DATE))
                .thenReturn(Set.of(101L, 102L));
        when(accountDirectory.findActiveAccountIdsByPersonIds(Set.of(100L, 101L, 102L)))
                .thenReturn(Map.of(100L, 1000L, 101L, 1001L));

        Set<Long> resolved = resolver.resolveRecipientAccountIds(
                NotificationTargetType.BY_FLOOR, NotificationUnitAudience.ALL_RELATED, List.of("5"));

        assertEquals(Set.of(1000L, 1001L), resolved);
    }

    @Test
    @DisplayName("BY_UNIT chỉ gọi ResidencyLookup khi chọn RESIDENTS_ONLY")
    void resolveByUnit_residentsOnly_doesNotQueryOwners() {
        when(unitLookup.filterActiveUnitIds(List.of(20L))).thenReturn(Set.of(20L));
        when(residencyLookup.findActiveResidentPersonIdsByUnitIds(Set.of(20L), EXPECTED_BUSINESS_DATE))
                .thenReturn(Set.of(200L));
        when(accountDirectory.findActiveAccountIdsByPersonIds(Set.of(200L)))
                .thenReturn(Map.of(200L, 2000L));

        Set<Long> resolved = resolver.resolveRecipientAccountIds(
                NotificationTargetType.BY_UNIT, NotificationUnitAudience.RESIDENTS_ONLY, List.of("20"));

        assertEquals(Set.of(2000L), resolved);
        verify(unitLookup, never()).findActiveOwnerAndBillingPersonIdsByUnitIds(any(), any());
    }

    @Test
    @DisplayName("BY_HOUSEHOLD lọc hộ ACTIVE theo ngày Asia/Ho_Chi_Minh")
    void resolveByHousehold_mapsMembersToActiveAccounts() {
        when(residencyLookup.filterActiveHouseholdIds(List.of(7L, 8L))).thenReturn(Set.of(7L));
        when(residencyLookup.findActiveMemberPersonIdsByHouseholdIds(Set.of(7L), EXPECTED_BUSINESS_DATE))
                .thenReturn(Set.of(300L, 301L));
        when(accountDirectory.findActiveAccountIdsByPersonIds(Set.of(300L, 301L)))
                .thenReturn(Map.of(300L, 3000L));

        Set<Long> resolved = resolver.resolveRecipientAccountIds(
                NotificationTargetType.BY_HOUSEHOLD, null, List.of("7", "8"));

        assertEquals(Set.of(3000L), resolved);
    }

    @Test
    @DisplayName("ALL_ACTIVE_ACCOUNTS, BY_ROLE, SPECIFIC_ACCOUNTS ủy quyền đúng AccountDirectory")
    void resolveDirectAccountModes() {
        when(accountDirectory.findAllActiveAccountIds()).thenReturn(List.of(1L, 2L));
        when(accountDirectory.findActiveAccountIdsByRoleCodes(List.of("ACCOUNTANT"))).thenReturn(List.of(3L));
        when(accountDirectory.filterActiveAccountIds(List.of(4L, 5L))).thenReturn(Set.of(4L));

        assertEquals(Set.of(1L, 2L), resolver.resolveRecipientAccountIds(
                NotificationTargetType.ALL_ACTIVE_ACCOUNTS, null, List.of()));
        assertEquals(Set.of(3L), resolver.resolveRecipientAccountIds(
                NotificationTargetType.BY_ROLE, null, List.of("ACCOUNTANT")));
        assertEquals(Set.of(4L), resolver.resolveRecipientAccountIds(
                NotificationTargetType.SPECIFIC_ACCOUNTS, null, List.of("4", "5")));
    }
}
