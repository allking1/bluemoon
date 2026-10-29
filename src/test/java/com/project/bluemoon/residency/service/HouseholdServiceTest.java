package com.project.bluemoon.residency.service;

import com.project.bluemoon.identity.service.IdentityReferenceService;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.response.HouseholdResponse;
import com.project.bluemoon.residency.entity.Household;
import com.project.bluemoon.residency.entity.HouseholdMembership;
import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HouseholdServiceTest {

    private static final Instant RECORDED_AT = Instant.parse("2026-10-29T01:00:00Z");
    private static final LocalDate VALID_FROM = LocalDate.of(2026, 10, 29);

    private HouseholdRepository householdRepository;
    private HouseholdMembershipRepository membershipRepository;
    private IdentityReferenceService identityReferenceService;
    private HouseholdService householdService;

    @BeforeEach
    void setUp() {
        householdRepository = mock(HouseholdRepository.class);
        membershipRepository = mock(HouseholdMembershipRepository.class);
        identityReferenceService = mock(IdentityReferenceService.class);
        Clock clock = Clock.fixed(RECORDED_AT, ZoneOffset.UTC);
        householdService = new HouseholdService(
                householdRepository,
                membershipRepository,
                identityReferenceService,
                clock);
    }

    @Test
    void createsHouseholdAndInitialHeadTogether() {
        CreateHouseholdRequest request = new CreateHouseholdRequest(" HH-001 ", 11L, VALID_FROM);
        when(identityReferenceService.accountExists(7L)).thenReturn(true);
        when(identityReferenceService.personExists(11L)).thenReturn(true);
        when(householdRepository.existsByCodeIgnoreCase("HH-001")).thenReturn(false);
        when(membershipRepository.hasMembershipOverlappingOpenEndedPeriod(11L, VALID_FROM))
                .thenReturn(false);
        when(householdRepository.save(any(Household.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(membershipRepository.save(any(HouseholdMembership.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        HouseholdResponse response = householdService.createHousehold(request, 7L);

        assertEquals("HH-001", response.householdCode());
        assertEquals(HouseholdStatus.ACTIVE, response.status());
        assertEquals(11L, response.headPersonId());
        assertEquals(VALID_FROM, response.validFrom());
        assertEquals(RECORDED_AT, response.createdAt());
        verify(householdRepository).save(any(Household.class));
        verify(membershipRepository).save(any(HouseholdMembership.class));
    }

    @Test
    void rejectsMissingHeadPersonBeforeWriting() {
        CreateHouseholdRequest request = new CreateHouseholdRequest("HH-001", 11L, VALID_FROM);
        when(identityReferenceService.accountExists(7L)).thenReturn(true);
        when(identityReferenceService.personExists(11L)).thenReturn(false);

        assertThrows(
                ResidencyReferenceNotFoundException.class,
                () -> householdService.createHousehold(request, 7L));

        verify(householdRepository, never()).save(any());
        verify(membershipRepository, never()).save(any());
    }

    @Test
    void rejectsDuplicateHouseholdCodeBeforeWriting() {
        CreateHouseholdRequest request = new CreateHouseholdRequest("HH-001", 11L, VALID_FROM);
        when(identityReferenceService.accountExists(7L)).thenReturn(true);
        when(identityReferenceService.personExists(11L)).thenReturn(true);
        when(householdRepository.existsByCodeIgnoreCase("HH-001")).thenReturn(true);

        assertThrows(
                ResidencyConflictException.class,
                () -> householdService.createHousehold(request, 7L));

        verify(householdRepository, never()).save(any());
        verify(membershipRepository, never()).save(any());
    }

    @Test
    void rejectsHeadWhoseMembershipOverlapsRequestedPeriod() {
        CreateHouseholdRequest request = new CreateHouseholdRequest("HH-001", 11L, VALID_FROM);
        when(identityReferenceService.accountExists(7L)).thenReturn(true);
        when(identityReferenceService.personExists(11L)).thenReturn(true);
        when(householdRepository.existsByCodeIgnoreCase("HH-001")).thenReturn(false);
        when(membershipRepository.hasMembershipOverlappingOpenEndedPeriod(11L, VALID_FROM))
                .thenReturn(true);

        assertThrows(
                ResidencyConflictException.class,
                () -> householdService.createHousehold(request, 7L));

        verify(householdRepository, never()).save(any());
        verify(membershipRepository, never()).save(any());
    }
}
