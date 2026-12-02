package com.project.bluemoon.contribution.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "contribution_campaign")
public class ContributionCampaign {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "campaign_id")
    private Long id;

    @Column(name = "campaign_code", nullable = false, length = 40)
    private String code;

    @Column(name = "campaign_name", nullable = false, length = 200)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on")
    private LocalDate endsOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private ContributionCampaignStatus status;

    @Column(name = "created_by_account_id", nullable = false, updatable = false)
    private Long createdByAccountId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "opened_by_account_id")
    private Long openedByAccountId;

    @Column(name = "opened_at")
    private Instant openedAt;

    @Column(name = "closed_by_account_id")
    private Long closedByAccountId;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected ContributionCampaign() {
    }

    private ContributionCampaign(String code,
                                 String name,
                                 String description,
                                 LocalDate startsOn,
                                 LocalDate endsOn,
                                 Long createdByAccountId,
                                 Instant createdAt) {
        this.code = code;
        this.name = name;
        this.description = description;
        this.startsOn = startsOn;
        this.endsOn = endsOn;
        this.status = ContributionCampaignStatus.DRAFT;
        this.createdByAccountId = createdByAccountId;
        this.createdAt = createdAt;
    }

    public static ContributionCampaign createDraft(String code,
                                                   String name,
                                                   String description,
                                                   LocalDate startsOn,
                                                   LocalDate endsOn,
                                                   Long createdByAccountId,
                                                   Instant createdAt) {
        return new ContributionCampaign(
                code, name, description, startsOn, endsOn, createdByAccountId, createdAt);
    }

    public void updateDraft(String code,
                            String name,
                            String description,
                            LocalDate startsOn,
                            LocalDate endsOn) {
        if (status != ContributionCampaignStatus.DRAFT) {
            throw new IllegalStateException("Only draft campaigns can be updated");
        }
        this.code = code;
        this.name = name;
        this.description = description;
        this.startsOn = startsOn;
        this.endsOn = endsOn;
    }

    public void open(Long actorAccountId, Instant openedAt) {
        if (status != ContributionCampaignStatus.DRAFT) {
            throw new IllegalStateException("Only draft campaigns can be opened");
        }
        this.status = ContributionCampaignStatus.OPEN;
        this.openedByAccountId = actorAccountId;
        this.openedAt = openedAt;
    }

    public void close(Long actorAccountId, Instant closedAt) {
        if (status != ContributionCampaignStatus.OPEN) {
            throw new IllegalStateException("Only open campaigns can be closed");
        }
        this.status = ContributionCampaignStatus.CLOSED;
        this.closedByAccountId = actorAccountId;
        this.closedAt = closedAt;
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public LocalDate getStartsOn() {
        return startsOn;
    }

    public LocalDate getEndsOn() {
        return endsOn;
    }

    public ContributionCampaignStatus getStatus() {
        return status;
    }

    public Long getCreatedByAccountId() {
        return createdByAccountId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Long getOpenedByAccountId() {
        return openedByAccountId;
    }

    public Instant getOpenedAt() {
        return openedAt;
    }

    public Long getClosedByAccountId() {
        return closedByAccountId;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public Long getVersion() {
        return version;
    }
}
