package com.project.bluemoon.contribution.service;

import java.time.LocalDate;

record ContributionCampaignOpenedNotificationEvent(
        long campaignId,
        String campaignCode,
        String campaignName,
        String description,
        LocalDate startsOn,
        LocalDate endsOn
) {}
