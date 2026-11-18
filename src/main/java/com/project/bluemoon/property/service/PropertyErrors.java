package com.project.bluemoon.property.service;

/**
 * Danh sách mã lỗi nghiệp vụ của module property.
 */
public final class PropertyErrors {
    private PropertyErrors() {}

    public static final String UNIT_NOT_ACTIVE = "UNIT_NOT_ACTIVE";
    public static final String EFFECTIVE_DATE_IN_FUTURE = "EFFECTIVE_DATE_IN_FUTURE";
    public static final String INVALID_EFFECTIVE_PERIOD = "INVALID_EFFECTIVE_PERIOD";
    public static final String OWNERSHIP_OVERLAP = "OWNERSHIP_OVERLAP";
    public static final String BUILDING_TENANT_CONFLICT = "BUILDING_TENANT_CONFLICT";
    public static final String OWNERSHIP_SHARE_EXCEEDS_100 = "OWNERSHIP_SHARE_EXCEEDS_100";
    public static final String OWNERSHIP_ALREADY_CLOSED = "OWNERSHIP_ALREADY_CLOSED";
    public static final String OWNERSHIP_HAS_ACTIVE_BILLING_RESPONSIBILITY =
            "OWNERSHIP_HAS_ACTIVE_BILLING_RESPONSIBILITY";

    public static final String BILLING_RESPONSIBILITY_OVERLAP = "BILLING_RESPONSIBILITY_OVERLAP";
    public static final String OWNERSHIP_ID_REQUIRED = "OWNERSHIP_ID_REQUIRED";
    public static final String OWNERSHIP_MISMATCH = "OWNERSHIP_MISMATCH";
    public static final String RESPONSIBILITY_OUTSIDE_OWNERSHIP = "RESPONSIBILITY_OUTSIDE_OWNERSHIP";
    public static final String BUILDING_TENANT_FORBIDS_OWNERSHIP = "BUILDING_TENANT_FORBIDS_OWNERSHIP";
    public static final String EVIDENCE_REQUIRED = "EVIDENCE_REQUIRED";
    public static final String UNIT_HAS_OWNER_IN_PERIOD = "UNIT_HAS_OWNER_IN_PERIOD";
    public static final String BILLING_RESPONSIBILITY_ALREADY_CLOSED =
            "BILLING_RESPONSIBILITY_ALREADY_CLOSED";

    public static final String NO_ACTIVE_OWNERSHIP_TO_TRANSFER = "NO_ACTIVE_OWNERSHIP_TO_TRANSFER";
    public static final String INVALID_TRANSFER_DATE = "INVALID_TRANSFER_DATE";
    public static final String DUPLICATE_NEW_OWNER = "DUPLICATE_NEW_OWNER";
    public static final String BILLING_REPRESENTATIVE_NOT_IN_NEW_OWNERS =
            "BILLING_REPRESENTATIVE_NOT_IN_NEW_OWNERS";
}
