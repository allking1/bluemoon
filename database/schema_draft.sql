-- BlueMoon V1 review schema, MySQL 8.4 / InnoDB / utf8mb4.
-- REVIEW ARTIFACT ONLY: not a Flyway migration and NOT applied to any database.
-- Describes a replacement database, NOT an additive change to the existing DB.
-- No CREATE DATABASE, USE, DROP, business seeds, users, grants or credentials.
-- All *_at values are supplied in UTC. Effective dates are local calendar dates.
-- Read DATABASE.md: cross-row, temporal, authorization and immutable-state rules
-- require application transactions; foreign keys and CHECKs do not enforce them.

CREATE TABLE person (
    person_id BIGINT NOT NULL AUTO_INCREMENT,
    full_name VARCHAR(200) NOT NULL,
    date_of_birth DATE NULL,
    gender VARCHAR(16) NULL,
    identity_number VARCHAR(32) NULL,
    phone_number VARCHAR(32) NULL,
    email VARCHAR(254) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (person_id),
    CONSTRAINT uq_person_identity UNIQUE (identity_number),
    CONSTRAINT ck_person_name CHECK (CHAR_LENGTH(TRIM(full_name)) > 0),
    CONSTRAINT ck_person_identity CHECK (identity_number IS NULL OR CHAR_LENGTH(TRIM(identity_number)) > 0),
    CONSTRAINT ck_person_gender CHECK (gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER', 'UNSPECIFIED')),
    CONSTRAINT ck_person_version CHECK (version >= 0),
    INDEX ix_person_name (full_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE app_role (
    role_id BIGINT NOT NULL AUTO_INCREMENT,
    role_code VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    role_name VARCHAR(100) NOT NULL,
    PRIMARY KEY (role_id),
    CONSTRAINT uq_role_code UNIQUE (role_code),
    CONSTRAINT ck_role_code CHECK (role_code IN ('ADMIN', 'MANAGER', 'ACCOUNTANT', 'USER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE user_account (
    account_id BIGINT NOT NULL AUTO_INCREMENT,
    person_id BIGINT NULL,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    status VARCHAR(24) NOT NULL,
    failed_login_count INT NOT NULL DEFAULT 0,
    locked_until DATETIME(6) NULL,
    credentials_version BIGINT NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (account_id),
    CONSTRAINT uq_account_username UNIQUE (username),
    CONSTRAINT uq_account_person UNIQUE (person_id),
    CONSTRAINT fk_account_person FOREIGN KEY (person_id) REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT ck_account_username CHECK (CHAR_LENGTH(TRIM(username)) > 0),
    CONSTRAINT ck_account_password CHECK (CHAR_LENGTH(password_hash) > 0),
    CONSTRAINT ck_account_status CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'DISABLED')),
    CONSTRAINT ck_account_active_person CHECK (status <> 'ACTIVE' OR person_id IS NOT NULL),
    CONSTRAINT ck_account_versions CHECK (failed_login_count >= 0 AND credentials_version >= 0 AND version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE user_role (
    account_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    assigned_by_account_id BIGINT NULL,
    assigned_at DATETIME(6) NOT NULL,
    PRIMARY KEY (account_id, role_id),
    CONSTRAINT fk_user_role_account FOREIGN KEY (account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_user_role_role FOREIGN KEY (role_id) REFERENCES app_role (role_id) ON DELETE RESTRICT,
    CONSTRAINT fk_user_role_actor FOREIGN KEY (assigned_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE account_verification_request (
    request_id BIGINT NOT NULL AUTO_INCREMENT,
    account_id BIGINT NOT NULL,
    claimed_full_name VARCHAR(200) NOT NULL,
    claimed_unit_code VARCHAR(40) NULL,
    status VARCHAR(16) NOT NULL,
    matched_person_id BIGINT NULL,
    evidence_ref VARCHAR(255) NULL,
    review_reason VARCHAR(255) NULL,
    submitted_at DATETIME(6) NOT NULL,
    reviewed_at DATETIME(6) NULL,
    reviewed_by_account_id BIGINT NULL,
    pending_account_id BIGINT GENERATED ALWAYS AS (CASE WHEN status = 'PENDING' THEN account_id ELSE NULL END) STORED,
    PRIMARY KEY (request_id),
    CONSTRAINT uq_verification_pending UNIQUE (pending_account_id),
    CONSTRAINT fk_verification_account FOREIGN KEY (account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_verification_person FOREIGN KEY (matched_person_id) REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_verification_reviewer FOREIGN KEY (reviewed_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_verification_name CHECK (CHAR_LENGTH(TRIM(claimed_full_name)) > 0),
    CONSTRAINT ck_verification_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_verification_review CHECK (
        (status = 'PENDING' AND matched_person_id IS NULL AND reviewed_at IS NULL
            AND reviewed_by_account_id IS NULL AND evidence_ref IS NULL AND review_reason IS NULL)
        OR (status = 'APPROVED' AND matched_person_id IS NOT NULL AND reviewed_at IS NOT NULL
            AND reviewed_by_account_id IS NOT NULL AND evidence_ref IS NOT NULL AND review_reason IS NOT NULL)
        OR (status = 'REJECTED' AND matched_person_id IS NULL AND reviewed_at IS NOT NULL
            AND reviewed_by_account_id IS NOT NULL AND review_reason IS NOT NULL)
    ),
    CONSTRAINT ck_verification_reason CHECK (review_reason IS NULL OR CHAR_LENGTH(TRIM(review_reason)) > 0),
    CONSTRAINT ck_verification_evidence CHECK (evidence_ref IS NULL OR CHAR_LENGTH(TRIM(evidence_ref)) > 0),
    CONSTRAINT ck_verification_time CHECK (reviewed_at IS NULL OR reviewed_at >= submitted_at),
    INDEX ix_verification_queue (status, submitted_at, request_id),
    INDEX ix_verification_account (account_id, submitted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE unit (
    unit_id BIGINT NOT NULL AUTO_INCREMENT,
    unit_code VARCHAR(40) NOT NULL,
    floor_number SMALLINT NOT NULL,
    unit_type VARCHAR(20) NOT NULL,
    billable_area_m2 DECIMAL(12,2) NULL,
    status VARCHAR(16) NOT NULL,
    activated_at DATETIME(6) NULL,
    created_by_account_id BIGINT NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (unit_id),
    CONSTRAINT uq_unit_code UNIQUE (unit_code),
    CONSTRAINT fk_unit_creator FOREIGN KEY (created_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_unit_code CHECK (CHAR_LENGTH(TRIM(unit_code)) > 0),
    CONSTRAINT ck_unit_type CHECK (unit_type IN ('APARTMENT', 'PENTHOUSE', 'KIOSK')),
    CONSTRAINT ck_unit_area CHECK (billable_area_m2 IS NULL OR billable_area_m2 > 0),
    CONSTRAINT ck_unit_status CHECK (status IN ('DRAFT', 'ACTIVE')),
    CONSTRAINT ck_unit_activation CHECK (
        (status = 'DRAFT' AND activated_at IS NULL)
        OR (status = 'ACTIVE' AND activated_at IS NOT NULL AND billable_area_m2 IS NOT NULL)
    ),
    CONSTRAINT ck_unit_version CHECK (version >= 0),
    INDEX ix_unit_location (floor_number, unit_type, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE unit_ownership (
    ownership_id BIGINT NOT NULL AUTO_INCREMENT,
    unit_id BIGINT NOT NULL,
    owner_person_id BIGINT NOT NULL,
    share_percentage DECIMAL(5,2) NULL,
    valid_from DATE NOT NULL,
    valid_to DATE NULL,
    recorded_by_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    PRIMARY KEY (ownership_id),
    CONSTRAINT uq_ownership_context UNIQUE (ownership_id, unit_id, owner_person_id),
    CONSTRAINT uq_ownership_start UNIQUE (unit_id, owner_person_id, valid_from),
    CONSTRAINT fk_ownership_unit FOREIGN KEY (unit_id) REFERENCES unit (unit_id) ON DELETE RESTRICT,
    CONSTRAINT fk_ownership_person FOREIGN KEY (owner_person_id) REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_ownership_recorder FOREIGN KEY (recorded_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_ownership_dates CHECK (valid_to IS NULL OR valid_to > valid_from),
    CONSTRAINT ck_ownership_share CHECK (share_percentage IS NULL OR (share_percentage > 0 AND share_percentage <= 100)),
    INDEX ix_ownership_unit_dates (unit_id, valid_from, valid_to),
    INDEX ix_ownership_person (owner_person_id, unit_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE billing_responsibility (
    responsibility_id BIGINT NOT NULL AUTO_INCREMENT,
    unit_id BIGINT NOT NULL,
    responsible_person_id BIGINT NOT NULL,
    responsibility_type VARCHAR(24) NOT NULL,
    ownership_id BIGINT NULL,
    valid_from DATE NOT NULL,
    valid_to DATE NULL,
    evidence_ref VARCHAR(255) NULL,
    recorded_by_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    PRIMARY KEY (responsibility_id),
    CONSTRAINT uq_responsibility_context UNIQUE (responsibility_id, unit_id, responsible_person_id),
    CONSTRAINT uq_responsibility_start UNIQUE (unit_id, valid_from),
    CONSTRAINT fk_responsibility_unit FOREIGN KEY (unit_id) REFERENCES unit (unit_id) ON DELETE RESTRICT,
    CONSTRAINT fk_responsibility_person FOREIGN KEY (responsible_person_id) REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_responsibility_ownership FOREIGN KEY (ownership_id, unit_id, responsible_person_id)
        REFERENCES unit_ownership (ownership_id, unit_id, owner_person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_responsibility_recorder FOREIGN KEY (recorded_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_responsibility_type CHECK (
        (responsibility_type = 'OWNER' AND ownership_id IS NOT NULL)
        OR (responsibility_type = 'BUILDING_TENANT' AND ownership_id IS NULL)
    ),
    CONSTRAINT ck_responsibility_dates CHECK (valid_to IS NULL OR valid_to > valid_from),
    INDEX ix_responsibility_unit_dates (unit_id, valid_from, valid_to),
    INDEX ix_responsibility_person (responsible_person_id, unit_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE household (
    household_id BIGINT NOT NULL AUTO_INCREMENT,
    household_code VARCHAR(40) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_by_account_id BIGINT NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (household_id),
    CONSTRAINT uq_household_code UNIQUE (household_code),
    CONSTRAINT fk_household_creator FOREIGN KEY (created_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_household_code CHECK (CHAR_LENGTH(TRIM(household_code)) > 0),
    CONSTRAINT ck_household_status CHECK (status IN ('ACTIVE', 'CLOSED')),
    CONSTRAINT ck_household_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE household_membership (
    membership_id BIGINT NOT NULL AUTO_INCREMENT,
    household_id BIGINT NOT NULL,
    person_id BIGINT NOT NULL,
    member_role VARCHAR(16) NOT NULL,
    relationship_to_head VARCHAR(100) NULL,
    valid_from DATE NOT NULL,
    valid_to DATE NULL,
    recorded_by_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    PRIMARY KEY (membership_id),
    CONSTRAINT uq_membership_start UNIQUE (household_id, person_id, valid_from),
    CONSTRAINT fk_membership_household FOREIGN KEY (household_id) REFERENCES household (household_id) ON DELETE RESTRICT,
    CONSTRAINT fk_membership_person FOREIGN KEY (person_id) REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_membership_recorder FOREIGN KEY (recorded_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_membership_role CHECK (member_role IN ('HEAD', 'MEMBER')),
    CONSTRAINT ck_membership_dates CHECK (valid_to IS NULL OR valid_to > valid_from),
    INDEX ix_membership_person_dates (person_id, valid_from, valid_to),
    INDEX ix_membership_head_dates (household_id, member_role, valid_from, valid_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE household_occupancy (
    occupancy_id BIGINT NOT NULL AUTO_INCREMENT,
    household_id BIGINT NOT NULL,
    unit_id BIGINT NOT NULL,
    valid_from DATE NOT NULL,
    valid_to DATE NULL,
    recorded_by_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    PRIMARY KEY (occupancy_id),
    CONSTRAINT uq_occupancy_start UNIQUE (household_id, valid_from),
    CONSTRAINT fk_occupancy_household FOREIGN KEY (household_id) REFERENCES household (household_id) ON DELETE RESTRICT,
    CONSTRAINT fk_occupancy_unit FOREIGN KEY (unit_id) REFERENCES unit (unit_id) ON DELETE RESTRICT,
    CONSTRAINT fk_occupancy_recorder FOREIGN KEY (recorded_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_occupancy_dates CHECK (valid_to IS NULL OR valid_to > valid_from),
    INDEX ix_occupancy_unit_dates (unit_id, valid_from, valid_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE residency_event (
    event_id BIGINT NOT NULL AUTO_INCREMENT,
    person_id BIGINT NOT NULL,
    household_id BIGINT NULL,
    unit_id BIGINT NULL,
    event_type VARCHAR(24) NOT NULL,
    valid_from DATE NOT NULL,
    valid_to DATE NULL,
    reason VARCHAR(255) NOT NULL,
    recorded_by_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    PRIMARY KEY (event_id),
    CONSTRAINT fk_residency_event_person FOREIGN KEY (person_id) REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_residency_event_household FOREIGN KEY (household_id) REFERENCES household (household_id) ON DELETE RESTRICT,
    CONSTRAINT fk_residency_event_unit FOREIGN KEY (unit_id) REFERENCES unit (unit_id) ON DELETE RESTRICT,
    CONSTRAINT fk_residency_event_recorder FOREIGN KEY (recorded_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_residency_event_type CHECK (event_type IN ('MOVE_IN', 'MOVE_OUT', 'TEMP_RESIDENCE', 'TEMP_ABSENCE')),
    CONSTRAINT ck_residency_event_dates CHECK (valid_to IS NULL OR valid_to > valid_from),
    CONSTRAINT ck_residency_event_reason CHECK (CHAR_LENGTH(TRIM(reason)) > 0),
    INDEX ix_residency_event_person (person_id, valid_from),
    INDEX ix_residency_event_household (household_id, valid_from)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE fee_type (
    fee_type_id BIGINT NOT NULL AUTO_INCREMENT,
    fee_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    fee_name VARCHAR(150) NOT NULL,
    calculation_method VARCHAR(24) NOT NULL,
    unit_of_measure VARCHAR(24) NOT NULL,
    is_mandatory TINYINT NOT NULL,
    is_active TINYINT NOT NULL,
    PRIMARY KEY (fee_type_id),
    CONSTRAINT uq_fee_code UNIQUE (fee_code),
    CONSTRAINT ck_fee_code CHECK (CHAR_LENGTH(TRIM(fee_code)) > 0),
    CONSTRAINT ck_fee_name CHECK (CHAR_LENGTH(TRIM(fee_name)) > 0),
    CONSTRAINT ck_fee_method CHECK (calculation_method IN ('AREA_RATE', 'QUANTITY_RATE', 'FIXED', 'EXTERNAL_AMOUNT')),
    CONSTRAINT ck_fee_flags CHECK (is_mandatory IN (0, 1) AND is_active IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE fee_rate (
    fee_rate_id BIGINT NOT NULL AUTO_INCREMENT,
    fee_type_id BIGINT NOT NULL,
    unit_type VARCHAR(20) NOT NULL,
    unit_price DECIMAL(18,4) NOT NULL,
    valid_from DATE NOT NULL,
    valid_to DATE NULL,
    recorded_by_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    PRIMARY KEY (fee_rate_id),
    CONSTRAINT uq_fee_rate_context UNIQUE (fee_rate_id, fee_type_id),
    CONSTRAINT uq_fee_rate_start UNIQUE (fee_type_id, unit_type, valid_from),
    CONSTRAINT fk_fee_rate_type FOREIGN KEY (fee_type_id) REFERENCES fee_type (fee_type_id) ON DELETE RESTRICT,
    CONSTRAINT fk_fee_rate_recorder FOREIGN KEY (recorded_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_fee_rate_unit_type CHECK (unit_type IN ('APARTMENT', 'PENTHOUSE', 'KIOSK')),
    CONSTRAINT ck_fee_rate_price CHECK (unit_price > 0),
    CONSTRAINT ck_fee_rate_dates CHECK (valid_to IS NULL OR valid_to > valid_from),
    INDEX ix_fee_rate_effective (fee_type_id, unit_type, valid_from, valid_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE invoice (
    invoice_id BIGINT NOT NULL AUTO_INCREMENT,
    invoice_number VARCHAR(64) NOT NULL,
    unit_id BIGINT NOT NULL,
    billing_month DATE NOT NULL,
    revision_number INT NOT NULL,
    responsibility_id BIGINT NOT NULL,
    billed_person_id BIGINT NOT NULL,
    billed_person_name_snapshot VARCHAR(200) NOT NULL,
    unit_code_snapshot VARCHAR(40) NOT NULL,
    billable_area_m2_snapshot DECIMAL(12,2) NOT NULL,
    due_date DATE NOT NULL,
    status VARCHAR(16) NOT NULL,
    replaces_invoice_id BIGINT NULL,
    created_by_account_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    issued_by_account_id BIGINT NULL,
    issued_at DATETIME(6) NULL,
    cancelled_by_account_id BIGINT NULL,
    cancelled_at DATETIME(6) NULL,
    cancellation_reason VARCHAR(255) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    active_unit_id BIGINT GENERATED ALWAYS AS (CASE WHEN status IN ('DRAFT', 'ISSUED') THEN unit_id ELSE NULL END) STORED,
    PRIMARY KEY (invoice_id),
    CONSTRAINT uq_invoice_number UNIQUE (invoice_number),
    CONSTRAINT uq_invoice_revision UNIQUE (unit_id, billing_month, revision_number),
    CONSTRAINT uq_invoice_active_month UNIQUE (active_unit_id, billing_month),
    CONSTRAINT uq_invoice_context UNIQUE (invoice_id, unit_id, billing_month),
    CONSTRAINT uq_invoice_replacement UNIQUE (replaces_invoice_id),
    CONSTRAINT fk_invoice_unit FOREIGN KEY (unit_id) REFERENCES unit (unit_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_billed_person FOREIGN KEY (billed_person_id) REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_responsibility FOREIGN KEY (responsibility_id, unit_id, billed_person_id)
        REFERENCES billing_responsibility (responsibility_id, unit_id, responsible_person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_replaces FOREIGN KEY (replaces_invoice_id, unit_id, billing_month)
        REFERENCES invoice (invoice_id, unit_id, billing_month) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_creator FOREIGN KEY (created_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_issuer FOREIGN KEY (issued_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_canceller FOREIGN KEY (cancelled_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_invoice_month CHECK (DAYOFMONTH(billing_month) = 1),
    CONSTRAINT ck_invoice_revision CHECK (revision_number > 0),
    CONSTRAINT ck_invoice_replacement_revision CHECK (
        (revision_number = 1 AND replaces_invoice_id IS NULL)
        OR (revision_number > 1 AND replaces_invoice_id IS NOT NULL)
    ),
    CONSTRAINT ck_invoice_area CHECK (billable_area_m2_snapshot > 0),
    CONSTRAINT ck_invoice_names CHECK (CHAR_LENGTH(TRIM(billed_person_name_snapshot)) > 0 AND CHAR_LENGTH(TRIM(unit_code_snapshot)) > 0),
    CONSTRAINT ck_invoice_due CHECK (due_date >= billing_month),
    CONSTRAINT ck_invoice_status CHECK (status IN ('DRAFT', 'ISSUED', 'CANCELLED')),
    CONSTRAINT ck_invoice_issue_metadata CHECK (
        (issued_at IS NULL AND issued_by_account_id IS NULL)
        OR (issued_at IS NOT NULL AND issued_by_account_id IS NOT NULL)
    ),
    CONSTRAINT ck_invoice_state CHECK (
        (status = 'DRAFT' AND issued_at IS NULL AND cancelled_at IS NULL
            AND cancelled_by_account_id IS NULL AND cancellation_reason IS NULL)
        OR (status = 'ISSUED' AND issued_at IS NOT NULL AND cancelled_at IS NULL
            AND cancelled_by_account_id IS NULL AND cancellation_reason IS NULL)
        OR (status = 'CANCELLED' AND cancelled_at IS NOT NULL
            AND cancelled_by_account_id IS NOT NULL AND cancellation_reason IS NOT NULL)
    ),
    CONSTRAINT ck_invoice_cancel_reason CHECK (cancellation_reason IS NULL OR CHAR_LENGTH(TRIM(cancellation_reason)) > 0),
    CONSTRAINT ck_invoice_version CHECK (version >= 0),
    INDEX ix_invoice_person_month (billed_person_id, billing_month, status),
    INDEX ix_invoice_debt (status, due_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE invoice_line (
    invoice_line_id BIGINT NOT NULL AUTO_INCREMENT,
    invoice_id BIGINT NOT NULL,
    line_number INT NOT NULL,
    fee_type_id BIGINT NOT NULL,
    fee_rate_id BIGINT NULL,
    description_snapshot VARCHAR(255) NOT NULL,
    calculation_method_snapshot VARCHAR(24) NOT NULL,
    unit_of_measure_snapshot VARCHAR(24) NOT NULL,
    quantity DECIMAL(14,4) NOT NULL,
    unit_price DECIMAL(18,4) NOT NULL,
    amount DECIMAL(18,0) GENERATED ALWAYS AS (ROUND(quantity * unit_price, 0)) STORED,
    PRIMARY KEY (invoice_line_id),
    CONSTRAINT uq_invoice_line_number UNIQUE (invoice_id, line_number),
    CONSTRAINT fk_invoice_line_invoice FOREIGN KEY (invoice_id) REFERENCES invoice (invoice_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_line_type FOREIGN KEY (fee_type_id) REFERENCES fee_type (fee_type_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_line_rate FOREIGN KEY (fee_rate_id, fee_type_id) REFERENCES fee_rate (fee_rate_id, fee_type_id) ON DELETE RESTRICT,
    CONSTRAINT ck_invoice_line_number CHECK (line_number > 0),
    CONSTRAINT ck_invoice_line_description CHECK (CHAR_LENGTH(TRIM(description_snapshot)) > 0),
    CONSTRAINT ck_invoice_line_method CHECK (calculation_method_snapshot IN ('AREA_RATE', 'QUANTITY_RATE', 'FIXED', 'EXTERNAL_AMOUNT')),
    CONSTRAINT ck_invoice_line_values CHECK (quantity > 0 AND unit_price > 0 AND amount > 0),
    CONSTRAINT ck_invoice_line_rate_required CHECK (calculation_method_snapshot = 'EXTERNAL_AMOUNT' OR fee_rate_id IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE contribution_campaign (
    campaign_id BIGINT NOT NULL AUTO_INCREMENT,
    campaign_code VARCHAR(40) NOT NULL,
    campaign_name VARCHAR(200) NOT NULL,
    description VARCHAR(500) NULL,
    starts_on DATE NOT NULL,
    ends_on DATE NULL,
    status VARCHAR(16) NOT NULL,
    created_by_account_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (campaign_id),
    CONSTRAINT uq_campaign_code UNIQUE (campaign_code),
    CONSTRAINT fk_campaign_creator FOREIGN KEY (created_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_campaign_name CHECK (CHAR_LENGTH(TRIM(campaign_code)) > 0 AND CHAR_LENGTH(TRIM(campaign_name)) > 0),
    CONSTRAINT ck_campaign_dates CHECK (ends_on IS NULL OR ends_on > starts_on),
    CONSTRAINT ck_campaign_status CHECK (status IN ('DRAFT', 'OPEN', 'CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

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
    CONSTRAINT fk_payment_payer FOREIGN KEY (payer_person_id) REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_payment_recorder FOREIGN KEY (recorded_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_payment_voider FOREIGN KEY (voided_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_payment_amount CHECK (total_amount > 0),
    CONSTRAINT ck_payment_name CHECK (CHAR_LENGTH(TRIM(payer_name_snapshot)) > 0),
    CONSTRAINT ck_payment_method CHECK (payment_method IN ('CASH', 'BANK_TRANSFER')),
    CONSTRAINT ck_payment_idempotency CHECK (CHAR_LENGTH(TRIM(idempotency_key)) > 0),
    CONSTRAINT ck_payment_state CHECK (
        (status = 'POSTED' AND voided_by_account_id IS NULL AND voided_at IS NULL AND void_reason IS NULL)
        OR (status = 'VOIDED' AND voided_by_account_id IS NOT NULL AND voided_at IS NOT NULL AND void_reason IS NOT NULL)
    ),
    CONSTRAINT ck_payment_void_reason CHECK (void_reason IS NULL OR CHAR_LENGTH(TRIM(void_reason)) > 0),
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
    CONSTRAINT fk_receipt_payment FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT,
    CONSTRAINT fk_receipt_invoice_line FOREIGN KEY (invoice_line_id) REFERENCES invoice_line (invoice_line_id) ON DELETE RESTRICT,
    CONSTRAINT fk_receipt_campaign FOREIGN KEY (campaign_id) REFERENCES contribution_campaign (campaign_id) ON DELETE RESTRICT,
    CONSTRAINT fk_receipt_household FOREIGN KEY (household_id) REFERENCES household (household_id) ON DELETE RESTRICT,
    CONSTRAINT ck_receipt_amount CHECK (amount > 0),
    CONSTRAINT ck_receipt_purpose CHECK (
        (purpose_type = 'FEE' AND invoice_line_id IS NOT NULL AND campaign_id IS NULL AND household_id IS NULL)
        OR (purpose_type = 'CONTRIBUTION' AND invoice_line_id IS NULL AND campaign_id IS NOT NULL AND household_id IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE audit_log (
    audit_id BIGINT NOT NULL AUTO_INCREMENT,
    actor_account_id BIGINT NULL,
    action_code VARCHAR(64) NOT NULL,
    entity_type VARCHAR(64) NOT NULL,
    entity_id BIGINT NULL,
    reason VARCHAR(255) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (audit_id),
    CONSTRAINT fk_audit_actor FOREIGN KEY (actor_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_audit_action CHECK (CHAR_LENGTH(TRIM(action_code)) > 0 AND CHAR_LENGTH(TRIM(entity_type)) > 0),
    CONSTRAINT ck_audit_reason CHECK (CHAR_LENGTH(TRIM(reason)) > 0),
    INDEX ix_audit_entity (entity_type, entity_id, occurred_at),
    INDEX ix_audit_actor_time (actor_account_id, occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
