package com.project.bluemoon.contribution.api;

import com.project.bluemoon.contribution.service.ContributionCampaignService;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

@Component
class ContributionTargetValidatorImpl implements ContributionTargetValidator {

    private final ContributionCampaignService campaignService;

    ContributionTargetValidatorImpl(ContributionCampaignService campaignService) {
        this.campaignService = campaignService;
    }

    @Override
    public ContributionTarget validateForCollection(long campaignId, long householdId, LocalDate receivedOn) {
        return campaignService.validateForCollection(campaignId, householdId, receivedOn);
    }

    @Override
    public ContributionTarget validateForSettlement(
            long campaignId, long householdId, Instant requestCreatedAt, Instant receivedAt) {
        return campaignService.validateForSettlement(campaignId, householdId, requestCreatedAt, receivedAt);
    }
}
