-- Migration: V12__create_collection.sql
-- Module: collection (BM-013, BM-014, BM-016)
-- Nội dung: tạo bảng payment và receipt
-- Phụ thuộc: V1 (person, user_account), V6 (household), V10 (contribution_campaign), V11 (invoice_line)
-- Lưu ý: Kiểm tra lại max version trên origin/main trước khi merge.

CREATE TABLE payment (
    payment_id BIGINT NOT NULL AUTO_INCREMENT,
    payment_number VARCHAR(64) NOT NULL,
    payer_person_id BIGINT NULL,
    payer_name_snapshot VARCHAR(200) NOT NULL,
    total_amount DECIMAL(18,0) NOT NULL,
    payment_method VARCHAR(20) NOT NULL,
    bank_reference VARCHAR(100) NULL,
    received_at DATETIME(6) NOT NULL,
    recorded_by_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    status VARCHAR(16) NOT NULL,
    idempotency_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_hash BINARY(32) NOT NULL,
    voided_by_account_id BIGINT NULL,
    voided_at DATETIME(6) NULL,
    void_reason VARCHAR(255) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (payment_id),
    CONSTRAINT uq_payment_number UNIQUE (payment_number),
    CONSTRAINT uq_payment_idempotency UNIQUE (recorded_by_account_id, idempotency_key),
    CONSTRAINT fk_payment_payer FOREIGN KEY (payer_person_id)
        REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_payment_recorder FOREIGN KEY (recorded_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_payment_voider FOREIGN KEY (voided_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_payment_amount CHECK (total_amount > 0),
    CONSTRAINT ck_payment_name CHECK (CHAR_LENGTH(TRIM(payer_name_snapshot)) > 0),
    CONSTRAINT ck_payment_method CHECK (payment_method IN ('CASH', 'BANK_TRANSFER')),
    -- [NEED-TEAM-AGREEMENT: M11] Chốt BANK_TRANSFER bắt buộc có bank_reference và CASH không dùng bank_reference
    CONSTRAINT ck_payment_bank_reference CHECK (
        (payment_method = 'CASH' AND bank_reference IS NULL)
        OR (payment_method = 'BANK_TRANSFER'
            AND bank_reference IS NOT NULL
            AND CHAR_LENGTH(TRIM(bank_reference)) > 0)
    ),
    CONSTRAINT ck_payment_idempotency CHECK (CHAR_LENGTH(TRIM(idempotency_key)) > 0),
    CONSTRAINT ck_payment_state CHECK (
        (status = 'POSTED'
            AND voided_by_account_id IS NULL
            AND voided_at IS NULL
            AND void_reason IS NULL)
        OR (status = 'VOIDED'
            AND voided_by_account_id IS NOT NULL
            AND voided_at IS NOT NULL
            AND void_reason IS NOT NULL)
    ),
    CONSTRAINT ck_payment_void_reason CHECK (
        void_reason IS NULL OR CHAR_LENGTH(TRIM(void_reason)) > 0
    ),
    CONSTRAINT ck_payment_version CHECK (version >= 0),
    INDEX ix_payment_cash_date (received_at, status, payment_method),
    INDEX ix_payment_payer (payer_person_id, received_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE receipt (
    receipt_id BIGINT NOT NULL AUTO_INCREMENT,
    receipt_number VARCHAR(64) NOT NULL,
    payment_id BIGINT NOT NULL,
    purpose_type VARCHAR(16) NOT NULL,
    invoice_line_id BIGINT NULL,
    campaign_id BIGINT NULL,
    household_id BIGINT NULL,
    amount DECIMAL(18,0) NOT NULL,
    PRIMARY KEY (receipt_id),
    CONSTRAINT uq_receipt_number UNIQUE (receipt_number),
    CONSTRAINT uq_receipt_payment_line UNIQUE (payment_id, invoice_line_id),
    CONSTRAINT uq_receipt_payment_contribution UNIQUE (payment_id, campaign_id, household_id),
    CONSTRAINT fk_receipt_payment FOREIGN KEY (payment_id)
        REFERENCES payment (payment_id) ON DELETE RESTRICT,
    CONSTRAINT fk_receipt_invoice_line FOREIGN KEY (invoice_line_id)
        REFERENCES invoice_line (invoice_line_id) ON DELETE RESTRICT,
    -- [BLOCKED-BY-@hunganh: B4] Bảng contribution_campaign nằm ở V10 trên nhánh origin/contribution
    CONSTRAINT fk_receipt_campaign FOREIGN KEY (campaign_id)
        REFERENCES contribution_campaign (campaign_id) ON DELETE RESTRICT,
    CONSTRAINT fk_receipt_household FOREIGN KEY (household_id)
        REFERENCES household (household_id) ON DELETE RESTRICT,
    CONSTRAINT ck_receipt_amount CHECK (amount > 0),
    CONSTRAINT ck_receipt_purpose CHECK (
        (purpose_type = 'FEE'
            AND invoice_line_id IS NOT NULL
            AND campaign_id IS NULL
            AND household_id IS NULL)
        OR (purpose_type = 'CONTRIBUTION'
            AND invoice_line_id IS NULL
            AND campaign_id IS NOT NULL
            AND household_id IS NOT NULL)
    ),
    INDEX ix_receipt_payment (payment_id),
    INDEX ix_receipt_invoice_line (invoice_line_id),
    INDEX ix_receipt_contribution (campaign_id, household_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;