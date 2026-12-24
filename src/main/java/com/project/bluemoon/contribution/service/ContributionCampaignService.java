package com.project.bluemoon.contribution.service;

import com.project.bluemoon.contribution.api.ContributionTarget;
import com.project.bluemoon.contribution.dto.request.CreateContributionCampaignRequest;
import com.project.bluemoon.contribution.dto.request.UpdateContributionCampaignRequest;
import com.project.bluemoon.contribution.dto.response.ContributionCampaignResponse;
import com.project.bluemoon.contribution.entity.ContributionCampaign;
import com.project.bluemoon.contribution.entity.ContributionCampaignStatus;
import com.project.bluemoon.contribution.repository.ContributionCampaignRepository;
import com.project.bluemoon.residency.api.HouseholdEligibility;
import com.project.bluemoon.residency.api.HouseholdLookup;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import com.project.bluemoon.shared.time.TimeConstants;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ContributionCampaignService {

    private static final Logger log = LoggerFactory.getLogger(ContributionCampaignService.class);

    private final ContributionCampaignRepository campaigns;
    private final HouseholdLookup householdLookup;
    private final CurrentAccount currentAccount;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    public ContributionCampaignService(ContributionCampaignRepository campaigns,
                                       HouseholdLookup householdLookup,
                                       CurrentAccount currentAccount,
                                       Clock clock,
                                       ApplicationEventPublisher eventPublisher) {
        this.campaigns = campaigns;
        this.householdLookup = householdLookup;
        this.currentAccount = currentAccount;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public ContributionCampaignResponse create(CreateContributionCampaignRequest request) {
        long actorAccountId = currentAccount.requireActiveManager();
        String code = request.campaignCode().trim();
        String name = request.campaignName().trim();
        String description = normalizeNullableText(request.description());
        validateDates(request.startsOn(), request.endsOn());

        if (campaigns.existsByCodeIgnoreCase(code)) {
            throw new ConflictException(
                    ContributionErrors.CAMPAIGN_CODE_EXISTS, "Campaign code already exists");
        }

        ContributionCampaign campaign = ContributionCampaign.createDraft(
                code,
                name,
                description,
                request.startsOn(),
                request.endsOn(),
                actorAccountId,
                clock.instant());
        return toResponse(saveWithIntegrityGuard(campaign));
    }

    @Transactional
    public ContributionCampaignResponse updateDraft(
            long campaignId, UpdateContributionCampaignRequest request) {
        currentAccount.requireActiveManager();
        ContributionCampaign campaign = campaigns.findByIdForUpdate(campaignId)
                .orElseThrow(() -> notFound(campaignId));
        if (campaign.getStatus() != ContributionCampaignStatus.DRAFT) {
            throw new ConflictException(
                    ContributionErrors.CAMPAIGN_STATUS_NOT_DRAFT,
                    "Only draft campaigns can be updated");
        }
        if (!Objects.equals(campaign.getVersion(), request.version())) {
            throw new ConflictException(
                    ContributionErrors.CAMPAIGN_VERSION_CONFLICT,
                    "Campaign was modified by another request");
        }
        validateDates(request.startsOn(), request.endsOn());

        String code = request.campaignCode().trim();
        String name = request.campaignName().trim();
        String description = normalizeNullableText(request.description());
        if (campaigns.existsByCodeIgnoreCaseAndIdNot(code, campaignId)) {
            throw new ConflictException(
                    ContributionErrors.CAMPAIGN_CODE_EXISTS, "Campaign code already exists");
        }

        campaign.updateDraft(code, name, description, request.startsOn(), request.endsOn());
        return toResponse(saveWithIntegrityGuard(campaign));
    }

    @Transactional(readOnly = true)
    public ContributionCampaignResponse get(long campaignId) {
        CurrentAccount.ActiveAccount actor = requireCampaignReader();
        boolean staff = isCampaignStaff(actor);
        ContributionCampaign campaign = campaigns.findById(campaignId)
                .orElseThrow(() -> notFound(campaignId));
        if (!staff && campaign.getStatus() == ContributionCampaignStatus.DRAFT) {
            throw notFound(campaignId);
        }
        return toResponse(campaign);
    }

    @Transactional(readOnly = true)
    public PageResponse<ContributionCampaignResponse> search(
            String campaignCode,
            String campaignName,
            ContributionCampaignStatus status,
            LocalDate effectiveOn,
            int page,
            int size) {
        CurrentAccount.ActiveAccount actor = requireCampaignReader();
        boolean staff = isCampaignStaff(actor);
        validatePageBounds(page, size);
        if (!staff && status == ContributionCampaignStatus.DRAFT) {
            return new PageResponse<>(List.of(), page, size, 0L, 0);
        }

        String codePattern = toContainsLikePattern(normalizeNullableText(campaignCode));
        String namePattern = toContainsLikePattern(normalizeNullableText(campaignName));
        Page<ContributionCampaign> result = campaigns.search(
                codePattern,
                namePattern,
                status,
                staff,
                effectiveOn,
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id")));
        return PageResponse.from(result, this::toResponse);
    }

    @Transactional
    public ContributionCampaignResponse open(long campaignId) {
        long actorAccountId = currentAccount.requireActiveManager();
        ContributionCampaign campaign = campaigns.findByIdForUpdate(campaignId)
                .orElseThrow(() -> notFound(campaignId));
        if (campaign.getStatus() != ContributionCampaignStatus.DRAFT) {
            throw new ConflictException(
                    ContributionErrors.CAMPAIGN_STATUS_NOT_DRAFT,
                    "Only draft campaigns can be opened");
        }
        LocalDate today = LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));
        if (campaign.getEndsOn() != null && !campaign.getEndsOn().isAfter(today)) {
            throw new ConflictException(
                    ContributionErrors.CAMPAIGN_ALREADY_ENDED,
                    "Campaign has already ended");
        }
        campaign.open(actorAccountId, clock.instant());
        ContributionCampaign saved = saveWithIntegrityGuard(campaign);
        publishOpenedNotification(saved);
        return toResponse(saved);
    }

    @Transactional
    public ContributionCampaignResponse close(long campaignId) {
        long actorAccountId = currentAccount.requireActiveManager();
        ContributionCampaign campaign = campaigns.findByIdForUpdate(campaignId)
                .orElseThrow(() -> notFound(campaignId));
        if (campaign.getStatus() != ContributionCampaignStatus.OPEN) {
            throw new ConflictException(
                    ContributionErrors.CAMPAIGN_STATUS_NOT_OPEN,
                    "Only open campaigns can be closed");
        }
        campaign.close(actorAccountId, clock.instant());
        return toResponse(saveWithIntegrityGuard(campaign));
    }

    /**
     * Cross-module validation contract for Collection (BM-016).
     * Requires an active caller transaction ({@code Propagation.MANDATORY}) so {@code FOR SHARE}
     * locks on both {@code contribution_campaign} and {@code household} remain held until
     * payment/receipt writes commit, and does not check HTTP roles.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ContributionTarget validateForCollection(long campaignId, long householdId, LocalDate receivedOn) {
        if (receivedOn == null) {
            throw new BusinessException(
                    ContributionErrors.INVALID_RECEIVED_DATE,
                    "Received date is required");
        }
        ContributionCampaign campaign = campaigns.findByIdForShare(campaignId)
                .orElseThrow(() -> notFound(campaignId));
        if (campaign.getStatus() != ContributionCampaignStatus.OPEN) {
            throw new ConflictException(
                    ContributionErrors.CAMPAIGN_STATUS_NOT_OPEN,
                    "Contribution campaign is not open");
        }
        return validateReceiptTarget(campaign, campaignId, householdId, receivedOn);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public ContributionTarget validateForSettlement(
            long campaignId, long householdId, Instant requestCreatedAt, Instant receivedAt) {
        if (requestCreatedAt == null || receivedAt == null) {
            throw new BusinessException(
                    ContributionErrors.INVALID_RECEIVED_DATE, "QR creation and receipt times are required");
        }
        if (receivedAt.isBefore(requestCreatedAt.truncatedTo(ChronoUnit.MINUTES))) {
            throw new BusinessException(ContributionErrors.INVALID_RECEIVED_DATE,
                    "Received time cannot precede the payment request creation time");
        }
        ContributionCampaign campaign = campaigns.findByIdForShare(campaignId)
                .orElseThrow(() -> notFound(campaignId));
        Instant closedAt = campaign.getClosedAt();
        if (campaign.getStatus() == ContributionCampaignStatus.DRAFT
                || (campaign.getStatus() == ContributionCampaignStatus.CLOSED
                    && (closedAt == null || !requestCreatedAt.isBefore(closedAt)))) {
            throw new ConflictException(ContributionErrors.CAMPAIGN_STATUS_NOT_OPEN,
                    "Campaign was not open for this payment request");
        }
        if (campaign.getStatus() == ContributionCampaignStatus.CLOSED && receivedAt.isAfter(closedAt)) {
            throw new ConflictException(ContributionErrors.CAMPAIGN_CLOSED_BEFORE_RECEIPT,
                    "Campaign closed before the transfer was received");
        }
        return validateReceiptTarget(campaign, campaignId, householdId,
                LocalDate.ofInstant(receivedAt, TimeConstants.BUSINESS_ZONE));
    }

    private ContributionTarget validateReceiptTarget(
            ContributionCampaign campaign, long campaignId, long householdId, LocalDate receivedOn) {
        if (receivedOn.isBefore(campaign.getStartsOn())
                || (campaign.getEndsOn() != null && !receivedOn.isBefore(campaign.getEndsOn()))) {
            throw new ConflictException(
                    ContributionErrors.CAMPAIGN_NOT_ELIGIBLE_ON_DATE,
                    "Contribution campaign is not effective on received date");
        }

        HouseholdEligibility eligibility = householdLookup.findEligibilityOnForShare(householdId, receivedOn);
        if (!eligibility.eligible()) {
            throw new ConflictException(
                    ContributionErrors.HOUSEHOLD_NOT_ELIGIBLE_ON_DATE,
                    "Household is not eligible on received date");
        }

        long resolvedCampaignId = campaign.getId() != null ? campaign.getId() : campaignId;
        return new ContributionTarget(
                resolvedCampaignId,
                campaign.getCode(),
                campaign.getName(),
                campaign.getStartsOn(),
                campaign.getEndsOn(),
                com.project.bluemoon.contribution.api.ContributionCampaignStatus.valueOf(
                        campaign.getStatus().name()),
                eligibility.householdId(),
                eligibility.householdCode(),
                eligibility.startedOn(),
                eligibility.closedOn(),
                receivedOn);
    }

    private ContributionCampaign saveWithIntegrityGuard(ContributionCampaign campaign) {
        try {
            return campaigns.saveAndFlush(campaign);
        } catch (DataIntegrityViolationException ex) {
            if (ContributionConstraintMatcher.isCampaignCodeUniqueViolation(ex)) {
                throw new ConflictException(
                        ContributionErrors.CAMPAIGN_CODE_EXISTS, "Campaign code already exists");
            }
            log.warn("Failed to save contribution campaign due to integrity constraint", ex);
            throw new ConflictException(
                    ContributionErrors.CAMPAIGN_CONSTRAINT,
                    "Campaign data conflicts with existing constraints");
        }
    }

    private static void validateDates(LocalDate startsOn, LocalDate endsOn) {
        if (startsOn == null || (endsOn != null && !endsOn.isAfter(startsOn))) {
            throw new BusinessException(
                    ContributionErrors.INVALID_CAMPAIGN_DATES,
                    "Campaign end date must be after start date");
        }
    }

    private static void validatePageBounds(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException(ContributionErrors.INVALID_PAGE, "Page or size is invalid");
        }
    }

    private static String normalizeNullableText(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String toContainsLikePattern(String value) {
        if (value == null) {
            return null;
        }
        String escaped = value.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private CurrentAccount.ActiveAccount requireCampaignReader() {
        return currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER");
    }

    private static boolean isCampaignStaff(CurrentAccount.ActiveAccount actor) {
        return actor.hasRole("MANAGER") || actor.hasRole("ACCOUNTANT");
    }

    private static ResourceNotFoundException notFound(long campaignId) {
        return new ResourceNotFoundException("Contribution campaign not found");
    }

    private void publishOpenedNotification(ContributionCampaign campaign) {
        eventPublisher.publishEvent(new ContributionCampaignOpenedNotificationEvent(
                campaign.getId(),
                campaign.getCode(),
                campaign.getName(),
                campaign.getDescription(),
                campaign.getStartsOn(),
                campaign.getEndsOn()));
    }

    private ContributionCampaignResponse toResponse(ContributionCampaign campaign) {
        return new ContributionCampaignResponse(
                campaign.getId(),
                campaign.getCode(),
                campaign.getName(),
                campaign.getDescription(),
                campaign.getStartsOn(),
                campaign.getEndsOn(),
                campaign.getStatus(),
                campaign.getCreatedByAccountId(),
                campaign.getCreatedAt(),
                campaign.getOpenedByAccountId(),
                campaign.getOpenedAt(),
                campaign.getClosedByAccountId(),
                campaign.getClosedAt(),
                campaign.getVersion());
    }
}
