package com.project.bluemoon.contribution.api;

import java.time.LocalDate;

/**
 * Validated contribution campaign and household snapshot for Collection receipt recording.
 */
public record ContributionTarget(
        long campaignId,
        String campaignCode,
        String campaignName,
        LocalDate campaignStartsOn,
        LocalDate campaignEndsOn,
        ContributionCampaignStatus campaignStatus,
        long householdId,
        String householdCode,
        LocalDate householdStartedOn,
        LocalDate householdClosedOn,
        LocalDate validatedOn) {
}
