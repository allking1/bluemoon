package com.project.bluemoon.contribution.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.project.bluemoon.contribution.dto.request.CreateContributionCampaignRequest;
import com.project.bluemoon.contribution.dto.request.UpdateContributionCampaignRequest;
import com.project.bluemoon.contribution.dto.response.ContributionCampaignResponse;
import com.project.bluemoon.contribution.entity.ContributionCampaign;
import com.project.bluemoon.contribution.entity.ContributionCampaignStatus;
import com.project.bluemoon.contribution.repository.ContributionCampaignRepository;
import com.project.bluemoon.residency.api.HouseholdLookup;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

class ContributionCampaignServiceTest {

    // 2026-12-09T17:00:00Z == 2026-12-10T00:00:00+07:00 (Asia/Ho_Chi_Minh)
    private static final Instant VN_MIDNIGHT_DEC_10 = Instant.parse("2026-12-09T17:00:00Z");
    // 2026-12-09T16:59:59Z == 2026-12-09T23:59:59+07:00 (Asia/Ho_Chi_Minh)
    private static final Instant VN_BEFORE_MIDNIGHT_DEC_09 = Instant.parse("2026-12-09T16:59:59Z");

    private ContributionCampaignRepository campaigns;
    private HouseholdLookup householdLookup;
    private CurrentAccount currentAccount;
    private ApplicationEventPublisher eventPublisher;
    private ContributionCampaignService service;

    @BeforeEach
    void setUp() {
        campaigns = mock(ContributionCampaignRepository.class);
        householdLookup = mock(HouseholdLookup.class);
        currentAccount = mock(CurrentAccount.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        service = serviceAt(VN_MIDNIGHT_DEC_10);
        when(currentAccount.requireActiveManager()).thenReturn(2L);
        when(currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER"))
                .thenReturn(new CurrentAccount.ActiveAccount(2L, 20L, Set.of("MANAGER")));
    }

    @Test
    void createTrimsFieldsNormalizesBlankDescriptionAndStartsDraft() {
        when(campaigns.saveAndFlush(any(ContributionCampaign.class)))
                .thenAnswer(inv -> {
                    ContributionCampaign saved = inv.getArgument(0);
                    ReflectionTestUtils.setField(saved, "id", 10L);
                    ReflectionTestUtils.setField(saved, "version", 0L);
                    return saved;
                });

        ContributionCampaignResponse res = service.create(new CreateContributionCampaignRequest(
                "  TET-2027  ",
                "  Quỹ Tết 2027  ",
                "   ",
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2027, 1, 15)));

        assertEquals(10L, res.campaignId());
        assertEquals("TET-2027", res.campaignCode());
        assertEquals("Quỹ Tết 2027", res.campaignName());
        assertNull(res.description());
        assertEquals(LocalDate.of(2026, 12, 1), res.startsOn());
        assertEquals(LocalDate.of(2027, 1, 15), res.endsOn());
        assertEquals(ContributionCampaignStatus.DRAFT, res.status());
        assertEquals(2L, res.createdByAccountId());
        assertEquals(VN_MIDNIGHT_DEC_10, res.createdAt());
        assertNull(res.openedByAccountId());
        assertNull(res.openedAt());
        assertNull(res.closedByAccountId());
        assertNull(res.closedAt());
        assertEquals(0L, res.version());
        verify(campaigns).existsByCodeIgnoreCase("TET-2027");
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void createAllowsNullEndsOnAndTrimsNonBlankDescription() {
        when(campaigns.saveAndFlush(any(ContributionCampaign.class)))
                .thenAnswer(inv -> {
                    ContributionCampaign saved = inv.getArgument(0);
                    ReflectionTestUtils.setField(saved, "id", 11L);
                    ReflectionTestUtils.setField(saved, "version", 0L);
                    return saved;
                });

        ContributionCampaignResponse res = service.create(new CreateContributionCampaignRequest(
                "OPEN-END",
                "Quỹ dài hạn",
                "  Mô tả tự nguyện  ",
                LocalDate.of(2026, 1, 1),
                null));

        assertEquals("Mô tả tự nguyện", res.description());
        assertNull(res.endsOn());
    }

    @Test
    void createRejectsEndDateEqualOrBeforeStartDate() {
        BusinessException equalDates = assertThrows(BusinessException.class, () -> service.create(
                new CreateContributionCampaignRequest(
                        "C-1", "Name", null, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 10))));
        assertEquals(ContributionErrors.INVALID_CAMPAIGN_DATES, equalDates.getCode());

        BusinessException beforeDates = assertThrows(BusinessException.class, () -> service.create(
                new CreateContributionCampaignRequest(
                        "C-2", "Name", null, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 9))));
        assertEquals(ContributionErrors.INVALID_CAMPAIGN_DATES, beforeDates.getCode());

        verify(campaigns, never()).saveAndFlush(any());
    }

    @Test
    void createRejectsDuplicateCodeFromPrecheckAndDbConstraintWithoutLeakingDbDetails() {
        when(campaigns.existsByCodeIgnoreCase("TET-2027")).thenReturn(true);
        ConflictException precheck = assertThrows(ConflictException.class, () -> service.create(
                new CreateContributionCampaignRequest(
                        "  TET-2027 ", "Name", null, LocalDate.of(2026, 12, 1), null)));
        assertEquals(ContributionErrors.CAMPAIGN_CODE_EXISTS, precheck.getCode());

        when(campaigns.existsByCodeIgnoreCase("RACE-2027")).thenReturn(false);
        var sql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry 'RACE-2027' for key 'bluemoon_test.contribution_campaign.uq_campaign_code'",
                "23000",
                1062);
        var hibernateEx = new ConstraintViolationException(
                "could not execute statement", sql, "contribution_campaign.uq_campaign_code");
        when(campaigns.saveAndFlush(any(ContributionCampaign.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate", hibernateEx));

        ConflictException race = assertThrows(ConflictException.class, () -> service.create(
                new CreateContributionCampaignRequest(
                        "RACE-2027", "Name", null, LocalDate.of(2026, 12, 1), null)));
        assertEquals(ContributionErrors.CAMPAIGN_CODE_EXISTS, race.getCode());
    }

    @Test
    void createMapsOtherIntegrityFailuresToCampaignConstraintWithoutMisclassifyingValues() {
        var misleadingSql = new SQLIntegrityConstraintViolationException(
                "Duplicate entry 'uq_campaign_code' for key 'contribution_campaign.other_key'",
                "23000",
                1062);
        when(campaigns.saveAndFlush(any(ContributionCampaign.class)))
                .thenThrow(new DataIntegrityViolationException("other", misleadingSql));

        ConflictException err = assertThrows(ConflictException.class, () -> service.create(
                new CreateContributionCampaignRequest(
                        "OTHER", "Name", null, LocalDate.of(2026, 12, 1), null)));
        assertEquals(ContributionErrors.CAMPAIGN_CONSTRAINT, err.getCode());
        assertFalse(err.getMessage().contains("contribution_campaign"));
        assertFalse(err.getMessage().contains("uq_campaign_code"));

        var fkSql = new SQLIntegrityConstraintViolationException(
                "Cannot add or update a child row: a foreign key constraint fails (`contribution_campaign`, CONSTRAINT `fk_campaign_creator`)",
                "23000",
                1452);
        var fkHibernate = new ConstraintViolationException("fk", fkSql, "fk_campaign_creator");
        when(campaigns.saveAndFlush(any(ContributionCampaign.class)))
                .thenThrow(new DataIntegrityViolationException("fk", fkHibernate));

        ConflictException fkErr = assertThrows(ConflictException.class, () -> service.create(
                new CreateContributionCampaignRequest(
                        "FK-ERR", "Name", null, LocalDate.of(2026, 12, 1), null)));
        assertEquals(ContributionErrors.CAMPAIGN_CONSTRAINT, fkErr.getCode());
        assertFalse(fkErr.getMessage().contains("fk_campaign_creator"));
    }

    @Test
    void updateDraftValidatesStateVersionDatesAndUniqueness() {
        ContributionCampaign draft = campaign(5L, "OLD", ContributionCampaignStatus.DRAFT,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 20), 0L);
        when(campaigns.findByIdForUpdate(5L)).thenReturn(Optional.of(draft));
        when(campaigns.existsByCodeIgnoreCaseAndIdNot("NEW-CODE", 5L)).thenReturn(false);
        when(campaigns.saveAndFlush(draft)).thenReturn(draft);

        ContributionCampaignResponse updated = service.updateDraft(5L, new UpdateContributionCampaignRequest(
                "  NEW-CODE  ", "  Updated Name ", "   ",
                LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 31), 0L));
        assertEquals("NEW-CODE", updated.campaignCode());
        assertEquals("Updated Name", updated.campaignName());
        assertNull(updated.description());
        assertEquals(LocalDate.of(2026, 12, 2), updated.startsOn());
        assertEquals(LocalDate.of(2026, 12, 31), updated.endsOn());

        ConflictException stale = assertThrows(ConflictException.class, () -> service.updateDraft(5L,
                new UpdateContributionCampaignRequest(
                        "NEW-CODE", "Name", null, LocalDate.of(2026, 12, 2), null, 99L)));
        assertEquals(ContributionErrors.CAMPAIGN_VERSION_CONFLICT, stale.getCode());

        BusinessException badDates = assertThrows(BusinessException.class, () -> service.updateDraft(5L,
                new UpdateContributionCampaignRequest(
                        "NEW-CODE", "Name", null, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 10), 0L)));
        assertEquals(ContributionErrors.INVALID_CAMPAIGN_DATES, badDates.getCode());

        when(campaigns.existsByCodeIgnoreCaseAndIdNot("DUP-CODE", 5L)).thenReturn(true);
        ConflictException dup = assertThrows(ConflictException.class, () -> service.updateDraft(5L,
                new UpdateContributionCampaignRequest(
                        "DUP-CODE", "Name", null, LocalDate.of(2026, 12, 2), null, 0L)));
        assertEquals(ContributionErrors.CAMPAIGN_CODE_EXISTS, dup.getCode());
    }

    @Test
    void updateDraftChecksStatusBeforeVersionAndRejectsOpenOrClosed() {
        ContributionCampaign open = campaign(6L, "OPEN-1", ContributionCampaignStatus.OPEN,
                LocalDate.of(2026, 12, 1), null, 1L);
        when(campaigns.findByIdForUpdate(6L)).thenReturn(Optional.of(open));

        ConflictException openErr = assertThrows(ConflictException.class, () -> service.updateDraft(6L,
                new UpdateContributionCampaignRequest(
                        "OPEN-1", "Name", null, LocalDate.of(2026, 12, 1), null, 0L)));
        assertEquals(ContributionErrors.CAMPAIGN_STATUS_NOT_DRAFT, openErr.getCode());

        ContributionCampaign closed = campaign(7L, "CLOSED-1", ContributionCampaignStatus.CLOSED,
                LocalDate.of(2026, 12, 1), null, 2L);
        when(campaigns.findByIdForUpdate(7L)).thenReturn(Optional.of(closed));

        ConflictException closedErr = assertThrows(ConflictException.class, () -> service.updateDraft(7L,
                new UpdateContributionCampaignRequest(
                        "CLOSED-1", "Name", null, LocalDate.of(2026, 12, 1), null, 2L)));
        assertEquals(ContributionErrors.CAMPAIGN_STATUS_NOT_DRAFT, closedErr.getCode());

        when(campaigns.findByIdForUpdate(999L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.updateDraft(999L,
                new UpdateContributionCampaignRequest(
                        "X", "Name", null, LocalDate.of(2026, 12, 1), null, 0L)));
    }

    @Test
    void createAndUpdateDraftAcceptAndPersistTrimmedFortyCharCampaignCode() {
        String code40 = "C".repeat(40);
        String updatedCode40 = "U".repeat(40);
        when(campaigns.saveAndFlush(any(ContributionCampaign.class)))
                .thenAnswer(inv -> {
                    ContributionCampaign saved = inv.getArgument(0);
                    if (saved.getId() == null) {
                        ReflectionTestUtils.setField(saved, "id", 15L);
                        ReflectionTestUtils.setField(saved, "version", 0L);
                    }
                    return saved;
                });

        ContributionCampaignResponse created = service.create(new CreateContributionCampaignRequest(
                "  " + code40 + "  ",
                "Đợt mã 40 ký tự",
                null,
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 31)));

        assertEquals(code40, created.campaignCode());
        assertEquals(40, created.campaignCode().length());
        verify(campaigns).existsByCodeIgnoreCase(code40);

        ContributionCampaign draft = campaign(15L, code40, ContributionCampaignStatus.DRAFT,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), 0L);
        when(campaigns.findByIdForUpdate(15L)).thenReturn(Optional.of(draft));
        when(campaigns.existsByCodeIgnoreCaseAndIdNot(updatedCode40, 15L)).thenReturn(false);

        ContributionCampaignResponse updated = service.updateDraft(15L, new UpdateContributionCampaignRequest(
                "  " + updatedCode40 + "  ",
                "Đợt mã 40 ký tự cập nhật",
                null,
                LocalDate.of(2026, 12, 2),
                null,
                0L));

        assertEquals(updatedCode40, updated.campaignCode());
        assertEquals(40, updated.campaignCode().length());
        assertEquals(updatedCode40, draft.getCode());
        verify(campaigns).existsByCodeIgnoreCaseAndIdNot(updatedCode40, 15L);
    }

    @Test
    void openRespectsVietnamTimezoneMidnightAndStartsOnBoundaries() {
        // At 2026-12-09T17:00:00Z, today in Asia/Ho_Chi_Minh is 2026-12-10
        ContributionCampaign endsTodayVn = campaign(1L, "END-TODAY", ContributionCampaignStatus.DRAFT,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10), 0L);
        when(campaigns.findByIdForUpdate(1L)).thenReturn(Optional.of(endsTodayVn));

        ConflictException endedErr = assertThrows(ConflictException.class, () -> service.open(1L));
        assertEquals(ContributionErrors.CAMPAIGN_ALREADY_ENDED, endedErr.getCode());
        verify(campaigns, never()).saveAndFlush(any());
        verifyNoInteractions(eventPublisher);

        // Same campaign opened 1 second earlier (2026-12-09T16:59:59Z = 2026-12-09 23:59:59 VN) succeeds
        ContributionCampaignService beforeMidnightService = serviceAt(VN_BEFORE_MIDNIGHT_DEC_09);
        when(campaigns.saveAndFlush(endsTodayVn)).thenReturn(endsTodayVn);
        ContributionCampaignResponse openedBeforeMidnight = beforeMidnightService.open(1L);
        assertEquals(ContributionCampaignStatus.OPEN, openedBeforeMidnight.status());
        assertEquals(2L, openedBeforeMidnight.openedByAccountId());
        assertEquals(VN_BEFORE_MIDNIGHT_DEC_09, openedBeforeMidnight.openedAt());

        ArgumentCaptor<ContributionCampaignOpenedNotificationEvent> eventCaptor =
                ArgumentCaptor.forClass(ContributionCampaignOpenedNotificationEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        ContributionCampaignOpenedNotificationEvent openedEvent = eventCaptor.getValue();
        assertEquals(1L, openedEvent.campaignId());
        assertEquals("END-TODAY", openedEvent.campaignCode());
        assertEquals("Name END-TODAY", openedEvent.campaignName());
        assertEquals("Desc", openedEvent.description());
        assertEquals(LocalDate.of(2026, 12, 1), openedEvent.startsOn());
        assertEquals(LocalDate.of(2026, 12, 10), openedEvent.endsOn());

        // Opening before startsOn and on startsOn at VN midnight (2026-12-10) succeeds
        ContributionCampaign beforeStart = campaign(2L, "FUTURE-START", ContributionCampaignStatus.DRAFT,
                LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 31), 0L);
        ContributionCampaign onStart = campaign(3L, "ON-START", ContributionCampaignStatus.DRAFT,
                LocalDate.of(2026, 12, 10), null, 0L);
        when(campaigns.findByIdForUpdate(2L)).thenReturn(Optional.of(beforeStart));
        when(campaigns.findByIdForUpdate(3L)).thenReturn(Optional.of(onStart));
        when(campaigns.saveAndFlush(any(ContributionCampaign.class))).thenAnswer(inv -> inv.getArgument(0));

        ContributionCampaignResponse r2 = service.open(2L);
        ContributionCampaignResponse r3 = service.open(3L);
        assertEquals(ContributionCampaignStatus.OPEN, r2.status());
        assertEquals(VN_MIDNIGHT_DEC_10, r2.openedAt());
        assertEquals(ContributionCampaignStatus.OPEN, r3.status());
    }

    @Test
    void openAllowsLateOpenWithAndWithoutEndDateAndRejectsExpiredEndDate() {
        // At 2026-12-09T17:00:00Z, today in Asia/Ho_Chi_Minh is 2026-12-10
        ContributionCampaign endedYesterday = campaign(4L, "END-PAST", ContributionCampaignStatus.DRAFT,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 9), 0L);
        when(campaigns.findByIdForUpdate(4L)).thenReturn(Optional.of(endedYesterday));

        ConflictException expiredErr = assertThrows(ConflictException.class, () -> service.open(4L));
        assertEquals(ContributionErrors.CAMPAIGN_ALREADY_ENDED, expiredErr.getCode());
        verify(campaigns, never()).saveAndFlush(any());

        ContributionCampaign lateOpenBounded = campaign(5L, "LATE-BOUNDED", ContributionCampaignStatus.DRAFT,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 11), 0L);
        ContributionCampaign lateOpenUnbounded = campaign(6L, "LATE-UNBOUNDED", ContributionCampaignStatus.DRAFT,
                LocalDate.of(2026, 12, 1), null, 0L);
        when(campaigns.findByIdForUpdate(5L)).thenReturn(Optional.of(lateOpenBounded));
        when(campaigns.findByIdForUpdate(6L)).thenReturn(Optional.of(lateOpenUnbounded));
        when(campaigns.saveAndFlush(any(ContributionCampaign.class))).thenAnswer(inv -> inv.getArgument(0));

        ContributionCampaignResponse boundedRes = service.open(5L);
        ContributionCampaignResponse unboundedRes = service.open(6L);
        assertEquals(ContributionCampaignStatus.OPEN, boundedRes.status());
        assertEquals(2L, boundedRes.openedByAccountId());
        assertEquals(VN_MIDNIGHT_DEC_10, boundedRes.openedAt());
        assertEquals(ContributionCampaignStatus.OPEN, unboundedRes.status());
        assertEquals(2L, unboundedRes.openedByAccountId());
        assertEquals(VN_MIDNIGHT_DEC_10, unboundedRes.openedAt());
    }

    @Test
    void openRejectsNonDraftAndCloseSupportsAnyEffectiveDateWindowWithoutReopening() {
        ContributionCampaign alreadyOpen = campaign(10L, "OPENED", ContributionCampaignStatus.OPEN,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), 1L);
        when(campaigns.findByIdForUpdate(10L)).thenReturn(Optional.of(alreadyOpen));

        ConflictException reopenOpen = assertThrows(ConflictException.class, () -> service.open(10L));
        assertEquals(ContributionErrors.CAMPAIGN_STATUS_NOT_DRAFT, reopenOpen.getCode());

        // Close allowed before startsOn, inside [startsOn, endsOn), and after endsOn
        ContributionCampaign openBeforeStart = campaign(11L, "CLOSE-EARLY", ContributionCampaignStatus.OPEN,
                LocalDate.of(2027, 1, 1), null, 1L);
        ContributionCampaign openAfterEnd = campaign(12L, "CLOSE-LATE", ContributionCampaignStatus.OPEN,
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), 1L);
        ContributionCampaign draft = campaign(13L, "DRAFT-ONLY", ContributionCampaignStatus.DRAFT,
                LocalDate.of(2026, 12, 1), null, 0L);
        when(campaigns.findByIdForUpdate(11L)).thenReturn(Optional.of(openBeforeStart));
        when(campaigns.findByIdForUpdate(12L)).thenReturn(Optional.of(openAfterEnd));
        when(campaigns.findByIdForUpdate(13L)).thenReturn(Optional.of(draft));
        when(campaigns.saveAndFlush(any(ContributionCampaign.class))).thenAnswer(inv -> inv.getArgument(0));

        ContributionCampaignResponse closedEarly = service.close(11L);
        assertEquals(ContributionCampaignStatus.CLOSED, closedEarly.status());
        assertEquals(2L, closedEarly.closedByAccountId());
        assertEquals(VN_MIDNIGHT_DEC_10, closedEarly.closedAt());

        ContributionCampaignResponse closedLate = service.close(12L);
        assertEquals(ContributionCampaignStatus.CLOSED, closedLate.status());

        // Cannot reopen closed campaign
        ConflictException reopenClosed = assertThrows(ConflictException.class, () -> service.open(11L));
        assertEquals(ContributionErrors.CAMPAIGN_STATUS_NOT_DRAFT, reopenClosed.getCode());

        // Cannot close closed or draft campaign
        ConflictException closeClosed = assertThrows(ConflictException.class, () -> service.close(11L));
        assertEquals(ContributionErrors.CAMPAIGN_STATUS_NOT_OPEN, closeClosed.getCode());
        ConflictException closeDraft = assertThrows(ConflictException.class, () -> service.close(13L));
        assertEquals(ContributionErrors.CAMPAIGN_STATUS_NOT_OPEN, closeDraft.getCode());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void getAndSearchEnforceRoleValidationAndLikeEscaping() {
        ContributionCampaign item = campaign(21L, "TET_2027%", ContributionCampaignStatus.OPEN,
                LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1), 1L);
        when(campaigns.findById(21L)).thenReturn(Optional.of(item));
        when(campaigns.findById(404L)).thenReturn(Optional.empty());

        assertEquals("TET_2027%", service.get(21L).campaignCode());
        assertThrows(ResourceNotFoundException.class, () -> service.get(404L));

        assertEquals(ContributionErrors.INVALID_PAGE,
                assertThrows(BusinessException.class, () -> service.search(null, null, null, null, -1, 20)).getCode());
        assertEquals(ContributionErrors.INVALID_PAGE,
                assertThrows(BusinessException.class, () -> service.search(null, null, null, null, 0, 0)).getCode());
        assertEquals(ContributionErrors.INVALID_PAGE,
                assertThrows(BusinessException.class, () -> service.search(null, null, null, null, 0, 101)).getCode());

        PageRequest expectedPage = PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "id"));
        when(campaigns.search(
                eq("%tet\\_2027\\%\\\\%"),
                eq("%quỹ\\_a%"),
                eq(ContributionCampaignStatus.OPEN),
                eq(true),
                eq(LocalDate.of(2026, 12, 10)),
                eq(expectedPage)))
                .thenReturn(new PageImpl<>(List.of(item), expectedPage, 1));

        PageResponse<ContributionCampaignResponse> page = service.search(
                "  TET_2027%\\  ",
                "  Quỹ_A ",
                ContributionCampaignStatus.OPEN,
                LocalDate.of(2026, 12, 10),
                0,
                20);
        assertEquals(1, page.totalElements());
        assertEquals(21L, page.items().getFirst().campaignId());

        when(campaigns.search(null, null, null, true, null, expectedPage))
                .thenReturn(new PageImpl<>(List.of(), expectedPage, 0));
        PageResponse<ContributionCampaignResponse> blankFiltered = service.search("   ", "", null, null, 0, 20);
        assertEquals(0, blankFiltered.totalElements());
    }

    @Test
    void residentReaderSeesOpenAndClosedCampaignsButDraftsAreHidden() {
        when(currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER"))
                .thenReturn(new CurrentAccount.ActiveAccount(9L, 90L, Set.of("USER")));

        ContributionCampaign draft = campaign(31L, "DRAFT-1", ContributionCampaignStatus.DRAFT,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), 0L);
        ContributionCampaign open = campaign(32L, "OPEN-1", ContributionCampaignStatus.OPEN,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), 1L);
        ContributionCampaign closed = campaign(33L, "CLOSED-1", ContributionCampaignStatus.CLOSED,
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), 2L);
        when(campaigns.findById(31L)).thenReturn(Optional.of(draft));
        when(campaigns.findById(32L)).thenReturn(Optional.of(open));
        when(campaigns.findById(33L)).thenReturn(Optional.of(closed));

        assertThrows(ResourceNotFoundException.class, () -> service.get(31L));
        assertEquals("OPEN-1", service.get(32L).campaignCode());
        assertEquals("CLOSED-1", service.get(33L).campaignCode());

        // Filtering status=DRAFT for USER returns empty page without querying repository
        PageResponse<ContributionCampaignResponse> draftPage = service.search(
                null, null, ContributionCampaignStatus.DRAFT, null, 0, 20);
        assertEquals(0, draftPage.totalElements());
        assertEquals(List.of(), draftPage.items());
        verify(campaigns, never()).search(any(), any(), eq(ContributionCampaignStatus.DRAFT), any(Boolean.class), any(), any());

        // Invalid page bounds still fail with INVALID_PAGE even when status=DRAFT
        assertEquals(ContributionErrors.INVALID_PAGE,
                assertThrows(BusinessException.class,
                        () -> service.search(null, null, ContributionCampaignStatus.DRAFT, null, -1, 20))
                        .getCode());

        // Search without status passes includeDraft=false
        PageRequest expectedPage = PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "id"));
        when(campaigns.search(null, null, null, false, null, expectedPage))
                .thenReturn(new PageImpl<>(List.of(open, closed), expectedPage, 2));
        PageResponse<ContributionCampaignResponse> visiblePage = service.search(null, null, null, null, 0, 20);
        assertEquals(2, visiblePage.totalElements());

        // Multi-role MANAGER + USER still sees DRAFT
        when(currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER"))
                .thenReturn(new CurrentAccount.ActiveAccount(2L, 20L, Set.of("MANAGER", "USER")));
        assertEquals("DRAFT-1", service.get(31L).campaignCode());
    }

    @Test
    void roleDenialPreventsRepositoryAccess() {
        when(currentAccount.requireActiveManager()).thenThrow(new AccessDeniedException("Forbidden"));
        when(currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER"))
                .thenThrow(new AccessDeniedException("Forbidden"));

        assertThrows(AccessDeniedException.class, () -> service.create(
                new CreateContributionCampaignRequest("A", "B", null, LocalDate.of(2026, 12, 1), null)));
        assertThrows(AccessDeniedException.class, () -> service.updateDraft(1L,
                new UpdateContributionCampaignRequest("A", "B", null, LocalDate.of(2026, 12, 1), null, 0L)));
        assertThrows(AccessDeniedException.class, () -> service.open(1L));
        assertThrows(AccessDeniedException.class, () -> service.close(1L));
        assertThrows(AccessDeniedException.class, () -> service.get(1L));
        assertThrows(AccessDeniedException.class, () -> service.search(null, null, null, null, 0, 20));
        verifyNoInteractions(campaigns);
    }

    private ContributionCampaignService serviceAt(Instant instant) {
        return new ContributionCampaignService(
                campaigns, householdLookup, currentAccount, Clock.fixed(instant, ZoneOffset.UTC), eventPublisher);
    }

    private static ContributionCampaign campaign(long id,
                                                 String code,
                                                 ContributionCampaignStatus status,
                                                 LocalDate startsOn,
                                                 LocalDate endsOn,
                                                 long version) {
        ContributionCampaign c = ContributionCampaign.createDraft(
                code, "Name " + code, "Desc", startsOn, endsOn, 2L, Instant.parse("2026-11-30T08:00:00Z"));
        ReflectionTestUtils.setField(c, "id", id);
        ReflectionTestUtils.setField(c, "version", version);
        if (status == ContributionCampaignStatus.OPEN) {
            c.open(2L, Instant.parse("2026-12-01T00:00:00Z"));
        } else if (status == ContributionCampaignStatus.CLOSED) {
            c.open(2L, Instant.parse("2026-12-01T00:00:00Z"));
            c.close(2L, Instant.parse("2026-12-05T00:00:00Z"));
        }
        return c;
    }
}
