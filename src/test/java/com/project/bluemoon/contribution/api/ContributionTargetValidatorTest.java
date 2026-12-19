package com.project.bluemoon.contribution.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.project.bluemoon.contribution.entity.ContributionCampaign;
import com.project.bluemoon.contribution.entity.ContributionCampaignStatus;
import com.project.bluemoon.contribution.repository.ContributionCampaignRepository;
import com.project.bluemoon.contribution.service.ContributionCampaignService;
import com.project.bluemoon.contribution.service.ContributionErrors;
import com.project.bluemoon.residency.api.HouseholdEligibility;
import com.project.bluemoon.residency.api.HouseholdLookup;
import com.project.bluemoon.residency.api.HouseholdStatus;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

class ContributionTargetValidatorTest {

    private static final Instant NOW = Instant.parse("2026-12-05T08:00:00Z");

    private ContributionCampaignRepository campaigns;
    private HouseholdLookup householdLookup;
    private CurrentAccount currentAccount;
    private ContributionTargetValidator validator;

    @BeforeEach
    void setUp() {
        campaigns = mock(ContributionCampaignRepository.class);
        householdLookup = mock(HouseholdLookup.class);
        currentAccount = mock(CurrentAccount.class);
        ContributionCampaignService service = new ContributionCampaignService(
                campaigns,
                householdLookup,
                currentAccount,
                Clock.fixed(NOW, ZoneOffset.UTC),
                mock(ApplicationEventPublisher.class));
        validator = new ContributionTargetValidatorImpl(service);
    }

    @Test
    void rejectsNullReceivedDateBeforeQueryingDependencies() {
        BusinessException err = assertThrows(BusinessException.class,
                () -> validator.validateForCollection(1L, 10L, null));
        assertEquals(ContributionErrors.INVALID_RECEIVED_DATE, err.getCode());
        verifyNoInteractions(campaigns, householdLookup, currentAccount);
    }

    @Test
    void throwsNotFoundWhenCampaignDoesNotExist() {
        when(campaigns.findByIdForShare(404L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> validator.validateForCollection(404L, 10L, LocalDate.of(2026, 12, 5)));
        verify(campaigns).findByIdForShare(404L);
        verifyNoMoreInteractions(campaigns);
        verifyNoInteractions(householdLookup, currentAccount);
    }

    @Test
    void rejectsDraftAndClosedCampaignsWithoutCallingHouseholdLookup() {
        ContributionCampaign draft = campaign(1L, ContributionCampaignStatus.DRAFT,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        ContributionCampaign closed = campaign(2L, ContributionCampaignStatus.CLOSED,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        when(campaigns.findByIdForShare(1L)).thenReturn(Optional.of(draft));
        when(campaigns.findByIdForShare(2L)).thenReturn(Optional.of(closed));

        ConflictException draftErr = assertThrows(ConflictException.class,
                () -> validator.validateForCollection(1L, 10L, LocalDate.of(2026, 12, 5)));
        assertEquals(ContributionErrors.CAMPAIGN_STATUS_NOT_OPEN, draftErr.getCode());

        ConflictException closedErr = assertThrows(ConflictException.class,
                () -> validator.validateForCollection(2L, 10L, LocalDate.of(2026, 12, 5)));
        assertEquals(ContributionErrors.CAMPAIGN_STATUS_NOT_OPEN, closedErr.getCode());

        verifyNoInteractions(householdLookup, currentAccount);
    }

    @Test
    void enforcesHalfOpenCampaignDateBoundaries() {
        LocalDate startsOn = LocalDate.of(2026, 12, 1);
        LocalDate endsOn = LocalDate.of(2026, 12, 31);
        ContributionCampaign open = campaign(3L, ContributionCampaignStatus.OPEN, startsOn, endsOn);
        when(campaigns.findByIdForShare(3L)).thenReturn(Optional.of(open));

        ConflictException beforeStart = assertThrows(ConflictException.class,
                () -> validator.validateForCollection(3L, 10L, startsOn.minusDays(1)));
        assertEquals(ContributionErrors.CAMPAIGN_NOT_ELIGIBLE_ON_DATE, beforeStart.getCode());

        ConflictException atEnd = assertThrows(ConflictException.class,
                () -> validator.validateForCollection(3L, 10L, endsOn));
        assertEquals(ContributionErrors.CAMPAIGN_NOT_ELIGIBLE_ON_DATE, atEnd.getCode());

        ConflictException afterEnd = assertThrows(ConflictException.class,
                () -> validator.validateForCollection(3L, 10L, endsOn.plusDays(1)));
        assertEquals(ContributionErrors.CAMPAIGN_NOT_ELIGIBLE_ON_DATE, afterEnd.getCode());

        verifyNoInteractions(householdLookup, currentAccount);
    }

    @Test
    void propagatesMissingHouseholdAndRejectsIneligibleHousehold() {
        LocalDate receivedOn = LocalDate.of(2026, 12, 5);
        ContributionCampaign open = campaign(4L, ContributionCampaignStatus.OPEN,
                LocalDate.of(2026, 12, 1), null);
        when(campaigns.findByIdForShare(4L)).thenReturn(Optional.of(open));
        when(householdLookup.findEligibilityOnForShare(999L, receivedOn))
                .thenThrow(new ResourceNotFoundException("Household not found"));
        when(householdLookup.findEligibilityOnForShare(20L, receivedOn))
                .thenReturn(new HouseholdEligibility(
                        20L, "H-20", HouseholdStatus.CLOSED,
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 5), receivedOn, false));

        assertThrows(ResourceNotFoundException.class,
                () -> validator.validateForCollection(4L, 999L, receivedOn));

        ConflictException ineligible = assertThrows(ConflictException.class,
                () -> validator.validateForCollection(4L, 20L, receivedOn));
        assertEquals(ContributionErrors.HOUSEHOLD_NOT_ELIGIBLE_ON_DATE, ineligible.getCode());
        verify(campaigns, times(2)).findByIdForShare(4L);
        verify(householdLookup).findEligibilityOnForShare(999L, receivedOn);
        verify(householdLookup).findEligibilityOnForShare(20L, receivedOn);
        verifyNoMoreInteractions(campaigns, householdLookup);
        verifyNoInteractions(currentAccount);
    }

    @Test
    void returnsValidatedTargetOnExactInclusiveBoundariesAndOpenEndCampaign() {
        LocalDate startsOn = LocalDate.of(2026, 12, 1);
        LocalDate endsOn = LocalDate.of(2026, 12, 31);
        ContributionCampaign bounded = campaign(5L, ContributionCampaignStatus.OPEN, startsOn, endsOn);
        ContributionCampaign unbounded = campaign(6L, ContributionCampaignStatus.OPEN, startsOn, null);
        when(campaigns.findByIdForShare(5L)).thenReturn(Optional.of(bounded));
        when(campaigns.findByIdForShare(6L)).thenReturn(Optional.of(unbounded));

        when(householdLookup.findEligibilityOnForShare(10L, startsOn))
                .thenReturn(new HouseholdEligibility(
                        10L, "H-010", HouseholdStatus.ACTIVE,
                        LocalDate.of(2026, 1, 1), null, startsOn, true));
        LocalDate lastDay = endsOn.minusDays(1);
        when(householdLookup.findEligibilityOnForShare(10L, lastDay))
                .thenReturn(new HouseholdEligibility(
                        10L, "H-010", HouseholdStatus.CLOSED,
                        LocalDate.of(2026, 1, 1), endsOn, lastDay, true));
        LocalDate laterDate = LocalDate.of(2027, 6, 15);
        when(householdLookup.findEligibilityOnForShare(10L, laterDate))
                .thenReturn(new HouseholdEligibility(
                        10L, "H-010", HouseholdStatus.ACTIVE,
                        LocalDate.of(2026, 1, 1), null, laterDate, true));

        ContributionTarget onStart = validator.validateForCollection(5L, 10L, startsOn);
        assertEquals(5L, onStart.campaignId());
        assertEquals("CODE-5", onStart.campaignCode());
        assertEquals("Name CODE-5", onStart.campaignName());
        assertEquals(startsOn, onStart.campaignStartsOn());
        assertEquals(endsOn, onStart.campaignEndsOn());
        assertEquals(com.project.bluemoon.contribution.api.ContributionCampaignStatus.OPEN,
                onStart.campaignStatus());
        assertEquals(10L, onStart.householdId());
        assertEquals("H-010", onStart.householdCode());
        assertEquals(LocalDate.of(2026, 1, 1), onStart.householdStartedOn());
        assertNull(onStart.householdClosedOn());
        assertEquals(startsOn, onStart.validatedOn());

        ContributionTarget onLastDay = validator.validateForCollection(5L, 10L, lastDay);
        assertEquals(endsOn, onLastDay.householdClosedOn());
        assertEquals(lastDay, onLastDay.validatedOn());

        ContributionTarget onOpenEnd = validator.validateForCollection(6L, 10L, laterDate);
        assertNull(onOpenEnd.campaignEndsOn());
        assertEquals(laterDate, onOpenEnd.validatedOn());

        verify(campaigns, times(2)).findByIdForShare(5L);
        verify(campaigns).findByIdForShare(6L);
        verify(householdLookup).findEligibilityOnForShare(10L, startsOn);
        verify(householdLookup).findEligibilityOnForShare(10L, lastDay);
        verify(householdLookup).findEligibilityOnForShare(10L, laterDate);
        verifyNoMoreInteractions(campaigns, householdLookup);
        verifyNoInteractions(currentAccount);
    }

    private static ContributionCampaign campaign(
            long id, ContributionCampaignStatus status, LocalDate startsOn, LocalDate endsOn) {
        ContributionCampaign c = ContributionCampaign.createDraft(
                "CODE-" + id, "Name CODE-" + id, null, startsOn, endsOn, 1L, NOW);
        ReflectionTestUtils.setField(c, "id", id);
        ReflectionTestUtils.setField(c, "version", 0L);
        if (status == ContributionCampaignStatus.OPEN) {
            c.open(1L, NOW);
        } else if (status == ContributionCampaignStatus.CLOSED) {
            c.open(1L, NOW);
            c.close(1L, NOW.plusSeconds(60));
        }
        return c;
    }
}
