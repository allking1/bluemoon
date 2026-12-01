package com.project.bluemoon.contribution.dto.response;

import com.project.bluemoon.contribution.entity.ContributionCampaignStatus;
import java.time.Instant;
import java.time.LocalDate;

public record ContributionCampaignResponse(
        Long campaignId,
        String campaignCode,
        String campaignName,
        String description,
        LocalDate startsOn,
        LocalDate endsOn,
        ContributionCampaignStatus status,
        Long createdByAccountId,
        Instant createdAt,
        Long openedByAccountId,
        Instant openedAt,
        Long closedByAccountId,
        Instant closedAt,
        Long version) {
}
