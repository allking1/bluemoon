-- Migration: V12__create_billing.sql
-- Module: billing (BM-010, BM-011, BM-012)
-- Nội dung: tạo bảng fee_type, fee_rate, invoice, invoice_line
-- Phụ thuộc: V1 (person, user_account), V4 (unit), V5 (billing_responsibility)
-- Lưu ý: Kiểm tra lại max version trên origin/main trước khi merge (V10 dành cho contribution).

CREATE TABLE fee_type (
    fee_type_id BIGINT NOT NULL AUTO_INCREMENT,
    fee_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    fee_name VARCHAR(150) NOT NULL,
    calculation_method VARCHAR(24) NOT NULL,
    unit_of_measure VARCHAR(24) NOT NULL,
    is_mandatory TINYINT NOT NULL,
    is_active TINYINT NOT NULL,
    created_by_account_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (fee_type_id),
    CONSTRAINT uq_fee_code UNIQUE (fee_code),
    CONSTRAINT fk_fee_type_creator FOREIGN KEY (created_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_fee_code CHECK (CHAR_LENGTH(TRIM(fee_code)) > 0),
    CONSTRAINT ck_fee_name CHECK (CHAR_LENGTH(TRIM(fee_name)) > 0),
    CONSTRAINT ck_fee_unit_of_measure CHECK (CHAR_LENGTH(TRIM(unit_of_measure)) > 0),
    -- [CONFIRMED: M1 / O-08] Đủ 4 phương pháp tính khớp schema_draft.sql (generate-monthly tự tính AREA_RATE và FIXED)
    CONSTRAINT ck_fee_method CHECK (calculation_method IN ('AREA_RATE', 'QUANTITY_RATE', 'FIXED', 'EXTERNAL_AMOUNT')),
    CONSTRAINT ck_fee_flags CHECK (is_mandatory IN (0, 1) AND is_active IN (0, 1)),
    CONSTRAINT ck_fee_type_version CHECK (version >= 0)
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
    closed_by_account_id BIGINT NULL,
    closed_at DATETIME(6) NULL,
    active_unit_type VARCHAR(20) GENERATED ALWAYS AS (
        CASE WHEN valid_to IS NULL THEN unit_type ELSE NULL END
    ) STORED,
    PRIMARY KEY (fee_rate_id),
    CONSTRAINT uq_fee_rate_context UNIQUE (fee_rate_id, fee_type_id),
    CONSTRAINT uq_fee_rate_start UNIQUE (fee_type_id, unit_type, valid_from),
    CONSTRAINT uq_fee_rate_open UNIQUE (fee_type_id, active_unit_type),
    CONSTRAINT fk_fee_rate_type FOREIGN KEY (fee_type_id)
        REFERENCES fee_type (fee_type_id) ON DELETE RESTRICT,
    CONSTRAINT fk_fee_rate_recorder FOREIGN KEY (recorded_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_fee_rate_closer FOREIGN KEY (closed_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_fee_rate_unit_type CHECK (unit_type IN ('APARTMENT', 'PENTHOUSE', 'KIOSK')),
    CONSTRAINT ck_fee_rate_price CHECK (unit_price > 0),
    CONSTRAINT ck_fee_rate_dates CHECK (valid_to IS NULL OR valid_to > valid_from),
    CONSTRAINT ck_fee_rate_closure_audit CHECK (
        (closed_by_account_id IS NULL AND closed_at IS NULL)
        OR (closed_by_account_id IS NOT NULL AND closed_at IS NOT NULL AND valid_to IS NOT NULL)
    ),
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
    unit_type_snapshot VARCHAR(20) NOT NULL,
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
    active_unit_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN status IN ('DRAFT', 'ISSUED') THEN unit_id ELSE NULL END
    ) STORED,
    PRIMARY KEY (invoice_id),
    CONSTRAINT uq_invoice_number UNIQUE (invoice_number),
    CONSTRAINT uq_invoice_revision UNIQUE (unit_id, billing_month, revision_number),
    CONSTRAINT uq_invoice_active_month UNIQUE (active_unit_id, billing_month),
    CONSTRAINT uq_invoice_context UNIQUE (invoice_id, unit_id, billing_month),
    CONSTRAINT uq_invoice_replacement UNIQUE (replaces_invoice_id),
    CONSTRAINT fk_invoice_unit FOREIGN KEY (unit_id)
        REFERENCES unit (unit_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_billed_person FOREIGN KEY (billed_person_id)
        REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_responsibility FOREIGN KEY (responsibility_id, unit_id, billed_person_id)
        REFERENCES billing_responsibility (responsibility_id, unit_id, responsible_person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_replaces FOREIGN KEY (replaces_invoice_id, unit_id, billing_month)
        REFERENCES invoice (invoice_id, unit_id, billing_month) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_creator FOREIGN KEY (created_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_issuer FOREIGN KEY (issued_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_canceller FOREIGN KEY (cancelled_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_invoice_month CHECK (DAYOFMONTH(billing_month) = 1),
    CONSTRAINT ck_invoice_revision CHECK (revision_number > 0),
    CONSTRAINT ck_invoice_replacement_revision CHECK (
        (revision_number = 1 AND replaces_invoice_id IS NULL)
        OR (revision_number > 1 AND replaces_invoice_id IS NOT NULL)
    ),
    CONSTRAINT ck_invoice_unit_type CHECK (unit_type_snapshot IN ('APARTMENT', 'PENTHOUSE', 'KIOSK')),
    CONSTRAINT ck_invoice_area CHECK (billable_area_m2_snapshot > 0),
    CONSTRAINT ck_invoice_names CHECK (
        CHAR_LENGTH(TRIM(billed_person_name_snapshot)) > 0
        AND CHAR_LENGTH(TRIM(unit_code_snapshot)) > 0
    ),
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
    CONSTRAINT ck_invoice_cancel_reason CHECK (
        cancellation_reason IS NULL OR CHAR_LENGTH(TRIM(cancellation_reason)) > 0
    ),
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
    amount DECIMAL(18,0) NOT NULL,
    -- [NEED-TEAM-AGREEMENT: M6/ARCH-01] Cột tổng hợp đã thu trên dòng hóa đơn giúp kiểm tra L-08/L-10 và khóa FOR UPDATE giữ phân tầng 1 chiều collection -> billing
    paid_amount DECIMAL(18,0) NOT NULL DEFAULT 0,
    PRIMARY KEY (invoice_line_id),
    CONSTRAINT uq_invoice_line_number UNIQUE (invoice_id, line_number),
    CONSTRAINT fk_invoice_line_invoice FOREIGN KEY (invoice_id)
        REFERENCES invoice (invoice_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_line_type FOREIGN KEY (fee_type_id)
        REFERENCES fee_type (fee_type_id) ON DELETE RESTRICT,
    CONSTRAINT fk_invoice_line_rate FOREIGN KEY (fee_rate_id, fee_type_id)
        REFERENCES fee_rate (fee_rate_id, fee_type_id) ON DELETE RESTRICT,
    CONSTRAINT ck_invoice_line_number CHECK (line_number > 0),
    CONSTRAINT ck_invoice_line_description CHECK (CHAR_LENGTH(TRIM(description_snapshot)) > 0),
    CONSTRAINT ck_invoice_line_uom CHECK (CHAR_LENGTH(TRIM(unit_of_measure_snapshot)) > 0),
    CONSTRAINT ck_invoice_line_method CHECK (
        calculation_method_snapshot IN ('AREA_RATE', 'QUANTITY_RATE', 'FIXED', 'EXTERNAL_AMOUNT')
    ),
    CONSTRAINT ck_invoice_line_values CHECK (
        quantity > 0
        AND unit_price > 0
        AND amount > 0
        AND amount = ROUND(quantity * unit_price, 0)
    ),
    CONSTRAINT ck_invoice_line_paid CHECK (paid_amount >= 0 AND paid_amount <= amount),
    CONSTRAINT ck_invoice_line_rate_required CHECK (
        (calculation_method_snapshot = 'EXTERNAL_AMOUNT' AND fee_rate_id IS NULL)
        OR (calculation_method_snapshot <> 'EXTERNAL_AMOUNT' AND fee_rate_id IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;