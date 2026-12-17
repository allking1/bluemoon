package com.project.bluemoon.contribution.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record CreateContributionCampaignRequest(
        @NotBlank @Size(max = 40) String campaignCode,
        @NotBlank @Size(max = 200) String campaignName,
        @Size(max = 500) String description,
        @NotNull LocalDate startsOn,
        LocalDate endsOn) {

    public CreateContributionCampaignRequest {
        campaignCode = campaignCode == null ? null : campaignCode.trim();
    }
}
