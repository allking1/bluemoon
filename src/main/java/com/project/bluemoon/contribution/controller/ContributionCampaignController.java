package com.project.bluemoon.contribution.controller;

import com.project.bluemoon.contribution.dto.request.CreateContributionCampaignRequest;
import com.project.bluemoon.contribution.dto.request.UpdateContributionCampaignRequest;
import com.project.bluemoon.contribution.dto.response.ContributionCampaignResponse;
import com.project.bluemoon.contribution.entity.ContributionCampaignStatus;
import com.project.bluemoon.contribution.service.ContributionCampaignService;
import com.project.bluemoon.shared.api.PageResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/contribution-campaigns")
public class ContributionCampaignController {

    private final ContributionCampaignService campaignService;

    public ContributionCampaignController(ContributionCampaignService campaignService) {
        this.campaignService = campaignService;
    }

    @PostMapping
    public ResponseEntity<ContributionCampaignResponse> create(
            @Valid @RequestBody CreateContributionCampaignRequest request) {
        ContributionCampaignResponse response = campaignService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/contribution-campaigns/" + response.campaignId()))
                .body(response);
    }

    @PutMapping("/{campaignId}")
    public ResponseEntity<ContributionCampaignResponse> updateDraft(
            @PathVariable long campaignId,
            @Valid @RequestBody UpdateContributionCampaignRequest request) {
        return ResponseEntity.ok(campaignService.updateDraft(campaignId, request));
    }

    @GetMapping
    public ResponseEntity<PageResponse<ContributionCampaignResponse>> list(
            @RequestParam(required = false) String campaignCode,
            @RequestParam(required = false) String campaignName,
            @RequestParam(required = false) ContributionCampaignStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveOn,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(
                campaignService.search(campaignCode, campaignName, status, effectiveOn, page, size));
    }

    @GetMapping("/{campaignId}")
    public ResponseEntity<ContributionCampaignResponse> get(@PathVariable long campaignId) {
        return ResponseEntity.ok(campaignService.get(campaignId));
    }

    @PostMapping("/{campaignId}/open")
    public ResponseEntity<ContributionCampaignResponse> open(@PathVariable long campaignId) {
        return ResponseEntity.ok(campaignService.open(campaignId));
    }

    @PostMapping("/{campaignId}/close")
    public ResponseEntity<ContributionCampaignResponse> close(@PathVariable long campaignId) {
        return ResponseEntity.ok(campaignService.close(campaignId));
    }
}
