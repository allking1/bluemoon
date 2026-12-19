-- Migration: V16__create_payment_request.sql
-- Module: collection (resident self-payment requests with VietQR & accountant approval)
-- Nội dung: tạo bảng payment_request và payment_request_item
-- Phụ thuộc: V1 (person, user_account), V6 (household), V10 (contribution_campaign), V12 (invoice, invoice_line), V13 (payment)

CREATE TABLE payment_request (
    request_id BIGINT NOT NULL AUTO_INCREMENT,
    reference_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    requester_account_id BIGINT NOT NULL,
    payer_person_id BIGINT NOT NULL,
    payer_name_snapshot VARCHAR(200) NOT NULL,
    total_amount DECIMAL(18,0) NOT NULL,
    status VARCHAR(16) NOT NULL,
    qr_payload TEXT NOT NULL,
    bank_bin VARCHAR(16) NOT NULL,
    bank_name VARCHAR(120) NOT NULL,
    bank_account_no VARCHAR(64) NOT NULL,
    bank_account_name VARCHAR(120) NOT NULL,
    transfer_content VARCHAR(99) NOT NULL,
    accountant_message VARCHAR(255) NULL,
    resident_bank_ref VARCHAR(100) NULL,
    resident_note VARCHAR(255) NULL,
    expires_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    submitted_at DATETIME(6) NULL,
    reviewed_by_account_id BIGINT NULL,
    reviewed_at DATETIME(6) NULL,
    review_reason VARCHAR(255) NULL,
    approved_payment_id BIGINT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (request_id),
    CONSTRAINT uq_payment_request_ref UNIQUE (reference_code),
    CONSTRAINT uq_payment_request_payment UNIQUE (approved_payment_id),
    CONSTRAINT fk_pr_requester FOREIGN KEY (requester_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_pr_payer FOREIGN KEY (payer_person_id)
        REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_pr_reviewer FOREIGN KEY (reviewed_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_pr_payment FOREIGN KEY (approved_payment_id)
        REFERENCES payment (payment_id) ON DELETE RESTRICT,
    CONSTRAINT ck_pr_amount CHECK (total_amount > 0),
    CONSTRAINT ck_pr_status CHECK (
        status IN ('PENDING', 'SUBMITTED', 'APPROVED', 'REJECTED', 'CANCELLED', 'EXPIRED')
    ),
    CONSTRAINT ck_pr_version CHECK (version >= 0),
    INDEX ix_payment_request_payer (payer_person_id, created_at),
    INDEX ix_payment_request_status (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE payment_request_item (
    item_id BIGINT NOT NULL AUTO_INCREMENT,
    request_id BIGINT NOT NULL,
    purpose_type VARCHAR(16) NOT NULL,
    invoice_id BIGINT NULL,
    invoice_line_id BIGINT NULL,
    campaign_id BIGINT NULL,
    household_id BIGINT NULL,
    amount DECIMAL(18,0) NOT NULL,
    description_snapshot VARCHAR(255) NOT NULL,
    PRIMARY KEY (item_id),
    CONSTRAINT uq_pr_item_line UNIQUE (request_id, invoice_line_id),
    CONSTRAINT uq_pr_item_contrib UNIQUE (request_id, campaign_id, household_id),
    CONSTRAINT fk_pr_item_request FOREIGN KEY (request_id)
        REFERENCES payment_request (request_id) ON DELETE CASCADE,
    CONSTRAINT fk_pr_item_invoice FOREIGN KEY (invoice_id)
        REFERENCES invoice (invoice_id) ON DELETE RESTRICT,
    CONSTRAINT fk_pr_item_invoice_line FOREIGN KEY (invoice_line_id)
        REFERENCES invoice_line (invoice_line_id) ON DELETE RESTRICT,
    CONSTRAINT fk_pr_item_campaign FOREIGN KEY (campaign_id)
        REFERENCES contribution_campaign (campaign_id) ON DELETE RESTRICT,
    CONSTRAINT fk_pr_item_household FOREIGN KEY (household_id)
        REFERENCES household (household_id) ON DELETE RESTRICT,
    CONSTRAINT ck_pr_item_amount CHECK (amount > 0),
    CONSTRAINT ck_pr_item_purpose CHECK (
        (purpose_type = 'FEE'
            AND invoice_id IS NOT NULL
            AND invoice_line_id IS NOT NULL
            AND campaign_id IS NULL
            AND household_id IS NULL)
        OR (purpose_type = 'CONTRIBUTION'
            AND invoice_id IS NULL
            AND invoice_line_id IS NULL
            AND campaign_id IS NOT NULL
            AND household_id IS NOT NULL)
    ),
    INDEX ix_pr_item_request (request_id),
    INDEX ix_pr_item_invoice_line (invoice_line_id),
    INDEX ix_pr_item_contrib (campaign_id, household_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
