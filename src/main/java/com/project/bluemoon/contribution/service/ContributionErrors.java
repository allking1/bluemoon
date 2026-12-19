package com.project.bluemoon.contribution.service;

/**
 * Business error codes owned by the contribution module.
 */
public final class ContributionErrors {

    private ContributionErrors() {
    }

    public static final String INVALID_PAGE = "INVALID_PAGE";
    public static final String INVALID_CAMPAIGN_DATES = "INVALID_CAMPAIGN_DATES";
    public static final String INVALID_RECEIVED_DATE = "INVALID_RECEIVED_DATE";
    public static final String CAMPAIGN_CODE_EXISTS = "CAMPAIGN_CODE_EXISTS";
    public static final String CAMPAIGN_VERSION_CONFLICT = "CAMPAIGN_VERSION_CONFLICT";
    public static final String CAMPAIGN_STATUS_NOT_DRAFT = "CAMPAIGN_STATUS_NOT_DRAFT";
    public static final String CAMPAIGN_STATUS_NOT_OPEN = "CAMPAIGN_STATUS_NOT_OPEN";
    public static final String CAMPAIGN_CLOSED_BEFORE_RECEIPT = "CAMPAIGN_CLOSED_BEFORE_RECEIPT";
    public static final String CAMPAIGN_ALREADY_ENDED = "CAMPAIGN_ALREADY_ENDED";
    public static final String CAMPAIGN_NOT_ELIGIBLE_ON_DATE = "CAMPAIGN_NOT_ELIGIBLE_ON_DATE";
    public static final String HOUSEHOLD_NOT_ELIGIBLE_ON_DATE = "HOUSEHOLD_NOT_ELIGIBLE_ON_DATE";
    public static final String CAMPAIGN_CONSTRAINT = "CAMPAIGN_CONSTRAINT";
}
