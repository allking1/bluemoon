-- Migration: V5__create_unit_ownership_and_billing_responsibility.sql
-- Module: property (BM-007)
-- Nội dung: tạo bảng unit_ownership và billing_responsibility
-- Phụ thuộc: V1 (person, user_account), V4 (unit)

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
    CONSTRAINT fk_ownership_unit FOREIGN KEY (unit_id)
        REFERENCES unit (unit_id) ON DELETE RESTRICT,
    CONSTRAINT fk_ownership_person FOREIGN KEY (owner_person_id)
        REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_ownership_recorder FOREIGN KEY (recorded_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_ownership_dates CHECK (valid_to IS NULL OR valid_to > valid_from),
    CONSTRAINT ck_ownership_share CHECK (
        share_percentage IS NULL OR (share_percentage > 0 AND share_percentage <= 100)
    ),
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
    active_unit_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN valid_to IS NULL THEN unit_id ELSE NULL END
    ) STORED,
    PRIMARY KEY (responsibility_id),
    CONSTRAINT uq_responsibility_context UNIQUE (responsibility_id, unit_id, responsible_person_id),
    CONSTRAINT uq_responsibility_start UNIQUE (unit_id, valid_from),
    CONSTRAINT uq_responsibility_active_unit UNIQUE (active_unit_id),
    CONSTRAINT fk_responsibility_unit FOREIGN KEY (unit_id)
        REFERENCES unit (unit_id) ON DELETE RESTRICT,
    CONSTRAINT fk_responsibility_person FOREIGN KEY (responsible_person_id)
        REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_responsibility_ownership FOREIGN KEY (ownership_id, unit_id, responsible_person_id)
        REFERENCES unit_ownership (ownership_id, unit_id, owner_person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_responsibility_recorder FOREIGN KEY (recorded_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_responsibility_type CHECK (
        (responsibility_type = 'OWNER' AND ownership_id IS NOT NULL)
        OR (responsibility_type = 'BUILDING_TENANT' AND ownership_id IS NULL
            AND evidence_ref IS NOT NULL AND CHAR_LENGTH(TRIM(evidence_ref)) > 0)
    ),
    CONSTRAINT ck_responsibility_dates CHECK (valid_to IS NULL OR valid_to > valid_from),
    CONSTRAINT ck_responsibility_evidence CHECK (
        evidence_ref IS NULL OR CHAR_LENGTH(TRIM(evidence_ref)) > 0
    ),
    INDEX ix_responsibility_unit_dates (unit_id, valid_from, valid_to),
    INDEX ix_responsibility_person (responsible_person_id, unit_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
