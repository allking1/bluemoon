package com.project.bluemoon.collection.service;

/**
 * Danh sách mã lỗi nghiệp vụ của module collection (BM-013, BM-014, BM-016).
 */
public final class CollectionErrors {
    private CollectionErrors() {}

    public static final String INVALID_PAGE = "INVALID_PAGE";
    public static final String INVALID_IDEMPOTENCY_KEY = "INVALID_IDEMPOTENCY_KEY";
    public static final String IDEMPOTENCY_KEY_CONFLICT = "IDEMPOTENCY_KEY_CONFLICT";
    public static final String INVALID_PAYER_INFO = "INVALID_PAYER_INFO";
    public static final String INVALID_PAYMENT_AMOUNT = "INVALID_PAYMENT_AMOUNT";
    public static final String PAYMENT_AMOUNT_MISMATCH = "PAYMENT_AMOUNT_MISMATCH";
    public static final String INVALID_BANK_REFERENCE = "INVALID_BANK_REFERENCE";
    public static final String BANK_REFERENCE_EXISTS = "BANK_REFERENCE_EXISTS";
    public static final String INVALID_RECEIVED_AT = "INVALID_RECEIVED_AT";
    public static final String INVALID_DATE_RANGE = "INVALID_DATE_RANGE";
    public static final String INVALID_RECEIPT_TARGET = "INVALID_RECEIPT_TARGET";
    public static final String DUPLICATE_RECEIPT_TARGET = "DUPLICATE_RECEIPT_TARGET";
    public static final String PAYMENT_ALREADY_VOIDED = "PAYMENT_ALREADY_VOIDED";
    public static final String PAYMENT_CONSTRAINT = "PAYMENT_CONSTRAINT";
    public static final String PAYMENT_REQUEST_STATUS_INVALID = "PAYMENT_REQUEST_STATUS_INVALID";
    public static final String PAYMENT_REQUEST_EXPIRED = "PAYMENT_REQUEST_EXPIRED";
    public static final String CONTRIBUTION_HOUSEHOLD_FORBIDDEN = "CONTRIBUTION_HOUSEHOLD_FORBIDDEN";
    public static final String PAYMENT_REQUEST_LIMIT = "PAYMENT_REQUEST_LIMIT";
    public static final String PAYMENT_REQUEST_CONFLICT = "PAYMENT_REQUEST_CONFLICT";
}
