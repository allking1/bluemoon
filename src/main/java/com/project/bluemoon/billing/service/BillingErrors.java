package com.project.bluemoon.billing.service;

/**
 * Danh sách mã lỗi nghiệp vụ của module billing (BM-010, BM-011, BM-012, billing.api).
 */
public final class BillingErrors {
    private BillingErrors() {}

    public static final String INVALID_PAGE = "INVALID_PAGE";
    public static final String INVALID_EFFECTIVE_PERIOD = "INVALID_EFFECTIVE_PERIOD";

    // BM-010 FeeType & FeeRate
    public static final String FEE_CODE_INVALID = "FEE_CODE_INVALID";
    public static final String FEE_CODE_EXISTS = "FEE_CODE_EXISTS";
    public static final String FEE_TYPE_VERSION_CONFLICT = "FEE_TYPE_VERSION_CONFLICT";
    public static final String FEE_TYPE_IN_USE = "FEE_TYPE_IN_USE";
    public static final String FEE_TYPE_NOT_ACTIVE = "FEE_TYPE_NOT_ACTIVE";
    public static final String FEE_TYPE_METHOD_MISMATCH = "FEE_TYPE_METHOD_MISMATCH";
    public static final String FEE_RATE_OVERLAP = "FEE_RATE_OVERLAP";
    public static final String FEE_RATE_ALREADY_CLOSED = "FEE_RATE_ALREADY_CLOSED";
    public static final String FEE_RATE_NOT_FOUND_FOR_UNIT_TYPE = "FEE_RATE_NOT_FOUND_FOR_UNIT_TYPE";

    // BM-011 & BM-012 Invoice
    public static final String INVALID_BILLING_MONTH = "INVALID_BILLING_MONTH";
    public static final String INVALID_DUE_DATE = "INVALID_DUE_DATE";
    public static final String UNIT_NO_BILLING_RESPONSIBILITY = "UNIT_NO_BILLING_RESPONSIBILITY";
    public static final String INVOICE_ALREADY_EXISTS_FOR_MONTH = "INVOICE_ALREADY_EXISTS_FOR_MONTH";
    public static final String INVOICE_MONTH_REQUIRES_REPLACEMENT = "INVOICE_MONTH_REQUIRES_REPLACEMENT";
    public static final String INVOICE_VERSION_CONFLICT = "INVOICE_VERSION_CONFLICT";
    public static final String INVOICE_NOT_DRAFT = "INVOICE_NOT_DRAFT";
    public static final String INVOICE_ALREADY_CANCELLED = "INVOICE_ALREADY_CANCELLED";
    public static final String INVOICE_NOT_REPLACEABLE_STATE = "INVOICE_NOT_REPLACEABLE_STATE";
    public static final String INVOICE_ALREADY_REPLACED = "INVOICE_ALREADY_REPLACED";
    public static final String INVOICE_HAS_PAYMENTS = "INVOICE_HAS_PAYMENTS";
    public static final String INVOICE_EMPTY_LINES = "INVOICE_EMPTY_LINES";
    public static final String DUPLICATE_FEE_TYPE_IN_INVOICE = "DUPLICATE_FEE_TYPE_IN_INVOICE";
    public static final String INVOICE_LINE_INVALID_INPUT = "INVOICE_LINE_INVALID_INPUT";
    public static final String EXTERNAL_AMOUNT_WHOLE_VND_REQUIRED = "EXTERNAL_AMOUNT_WHOLE_VND_REQUIRED";

    // billing.api cho collection
    public static final String INVOICE_NOT_PAYABLE = "INVOICE_NOT_PAYABLE";
    public static final String DUPLICATE_INVOICE_LINE_ALLOCATION = "DUPLICATE_INVOICE_LINE_ALLOCATION";
    public static final String INVALID_ALLOCATION_AMOUNT = "INVALID_ALLOCATION_AMOUNT";
    public static final String PAYMENT_EXCEEDS_REMAINING_DEBT = "PAYMENT_EXCEEDS_REMAINING_DEBT";
    public static final String PAYMENT_REVERSAL_EXCEEDS_PAID = "PAYMENT_REVERSAL_EXCEEDS_PAID";

    public static final String BILLING_CONSTRAINT = "BILLING_CONSTRAINT";
}