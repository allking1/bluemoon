-- Migration V4__create_property_unit.sql
-- Module: Property (unit)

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
    CONSTRAINT fk_unit_creator FOREIGN KEY (created_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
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