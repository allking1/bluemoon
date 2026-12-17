package com.project.bluemoon.property.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.property.entity.BillingResponsibilityEntity;
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;
import com.project.bluemoon.property.repository.BillingResponsibilityRepository;
import com.project.bluemoon.property.repository.UnitOwnershipRepository;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.property.service.PropertyErrors;
import com.project.bluemoon.property.service.UnitOwnershipService;
import com.project.bluemoon.property.service.UnitService;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PropertyBillingLookupTest {
    private static final Instant NOW = Instant.parse("2026-11-01T00:00:00Z");
    private final UnitRepository units = mock(UnitRepository.class);
    private final UnitOwnershipRepository ownerships = mock(UnitOwnershipRepository.class);
    private final BillingResponsibilityRepository responsibilities =
            mock(BillingResponsibilityRepository.class);
    private final UnitService unitService = new UnitService(
            units,
            mock(CurrentAccount.class),
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final UnitOwnershipService ownershipService = new UnitOwnershipService(
            units,
            ownerships,
            responsibilities,
            mock(PersonDirectory.class),
            mock(CurrentAccount.class),
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final PropertyBillingLookup lookup =
            new PropertyBillingLookupImpl(unitService, ownershipService);

    @Test
    void findAllActiveUnitsReturnsPublicSummaries() {
        UnitEntity unit = activeUnit(1L, "A-101");
        when(units.findAllByStatusOrderByIdAsc(UnitStatus.ACTIVE)).thenReturn(List.of(unit));

        List<UnitSummary> summaries = lookup.findAllActiveUnits();

        assertEquals(1, summaries.size());
        assertEquals("A-101", summaries.get(0).unitCode());
        assertEquals(com.project.bluemoon.property.api.UnitStatus.ACTIVE, summaries.get(0).status());
    }

    @Test
    void findBillingRecipientForMonthForShareLocksUnitAndReadsDayOneSnapshot() {
        UnitEntity unit = activeUnit(10L, "A-201");
        LocalDate dayOne = LocalDate.of(2026, 12, 1);
        BillingResponsibilityEntity resp = new BillingResponsibilityEntity(
                10L,
                501L,
                com.project.bluemoon.property.entity.ResponsibilityType.OWNER,
                77L,
                LocalDate.of(2026, 1, 1),
                null,
                null,
                1L,
                NOW);
        ReflectionTestUtils.setField(resp, "id", 88L);

        when(units.findByIdForShare(10L)).thenReturn(Optional.of(unit));
        when(responsibilities.findEffectiveByUnitIdOnDate(10L, dayOne)).thenReturn(Optional.of(resp));

        Optional<BillingRecipient> result =
                lookup.findBillingRecipientForMonthForShare(10L, YearMonth.of(2026, 12));

        verify(units).findByIdForShare(10L);
        assertTrue(result.isPresent());
        BillingRecipient recipient = result.get();
        assertEquals(501L, recipient.responsiblePersonId());
        assertEquals(ResponsibilityType.OWNER, recipient.responsibilityType());
        assertEquals(77L, recipient.ownershipId());
        assertEquals(88L, recipient.responsibilityId());
    }

    @Test
    void findBillingRecipientReturnsEmptyForDraftUnitAndRejectsNullMonth() {
        UnitEntity draft = new UnitEntity(
                "D-01",
                (short) 1,
                UnitType.KIOSK,
                null,
                1L,
                NOW);
        ReflectionTestUtils.setField(draft, "id", 15L);
        when(units.findById(15L)).thenReturn(Optional.of(draft));

        assertTrue(lookup.findBillingRecipientForMonth(15L, YearMonth.of(2026, 12)).isEmpty());

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> lookup.findBillingRecipientForMonth(15L, null));
        assertEquals(PropertyErrors.INVALID_BILLING_MONTH, ex.getCode());
    }

    @Test
    void findBillingRecipientsForMonthMapsActiveUnitsById() {
        UnitEntity u1 = activeUnit(1L, "A-101");
        UnitEntity u2 = activeUnit(2L, "A-102");
        LocalDate dayOne = LocalDate.of(2026, 12, 1);

        BillingResponsibilityEntity r1 = new BillingResponsibilityEntity(
                1L,
                100L,
                com.project.bluemoon.property.entity.ResponsibilityType.BUILDING_TENANT,
                null,
                LocalDate.of(2026, 6, 1),
                null,
                "HD-THUE-01",
                1L,
                NOW);
        ReflectionTestUtils.setField(r1, "id", 91L);

        when(units.findAllByStatusAndIdInOrderByIdAsc(UnitStatus.ACTIVE, Set.of(1L, 2L)))
                .thenReturn(List.of(u1, u2));
        when(responsibilities.findEffectiveByUnitIdsOnDate(Set.of(1L, 2L), dayOne))
                .thenReturn(List.of(r1));

        Map<Long, BillingRecipient> map =
                lookup.findBillingRecipientsForMonth(List.of(1L, 2L), YearMonth.of(2026, 12));

        assertEquals(1, map.size());
        assertEquals(ResponsibilityType.BUILDING_TENANT, map.get(1L).responsibilityType());
        assertTrue(!map.containsKey(2L));
    }

    private static UnitEntity activeUnit(long id, String code) {
        UnitEntity unit = new UnitEntity(
                code,
                (short) 2,
                UnitType.APARTMENT,
                new BigDecimal("82.50"),
                1L,
                NOW);
        ReflectionTestUtils.setField(unit, "id", id);
        unit.activate(NOW);
        return unit;
    }
}