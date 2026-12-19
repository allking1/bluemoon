-- Migration: V14__create_parking_card.sql
-- Module: residency (BM-024)
-- Nội dung: quản lý đơn, thẻ và lịch sử hiệu lực thẻ gửi xe theo hộ
-- Phụ thuộc: V1, V6
CREATE TABLE parking_card (
    card_id BIGINT NOT NULL AUTO_INCREMENT,
    household_id BIGINT NOT NULL,
    requested_by_person_id BIGINT NULL,
    requested_by_account_id BIGINT NOT NULL,
    vehicle_type VARCHAR(16) NOT NULL,
    license_plate VARCHAR(32) NOT NULL,
    vehicle_description VARCHAR(200) NULL,
    card_number VARCHAR(40) NULL,
    status VARCHAR(16) NOT NULL,
    valid_from DATE NULL,
    valid_to DATE NULL,
    requested_at DATETIME(6) NOT NULL,
    reviewed_by_account_id BIGINT NULL,
    reviewed_at DATETIME(6) NULL,
    review_reason VARCHAR(255) NULL,
    revoked_by_account_id BIGINT NULL,
    revoked_at DATETIME(6) NULL,
    revoke_reason VARCHAR(255) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    active_license_plate VARCHAR(32) GENERATED ALWAYS AS
        (CASE WHEN status = 'ACTIVE' THEN license_plate ELSE NULL END) STORED,
    active_card_number VARCHAR(40) GENERATED ALWAYS AS
        (CASE WHEN status = 'ACTIVE' THEN card_number ELSE NULL END) STORED,
    reserved_license_plate VARCHAR(32) GENERATED ALWAYS AS
        (CASE WHEN status IN ('ACTIVE', 'PENDING') THEN license_plate ELSE NULL END) STORED,
    PRIMARY KEY (card_id),
    CONSTRAINT uq_parking_active_plate UNIQUE (active_license_plate),
    CONSTRAINT uq_parking_active_number UNIQUE (active_card_number),
    CONSTRAINT uq_parking_reserved_plate UNIQUE (reserved_license_plate),
    CONSTRAINT fk_parking_household FOREIGN KEY (household_id) REFERENCES household (household_id),
    CONSTRAINT fk_parking_person FOREIGN KEY (requested_by_person_id) REFERENCES person (person_id),
    CONSTRAINT fk_parking_requester FOREIGN KEY (requested_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT fk_parking_reviewer FOREIGN KEY (reviewed_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT fk_parking_revoker FOREIGN KEY (revoked_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_parking_vehicle CHECK (vehicle_type IN ('MOTORBIKE', 'CAR')),
    CONSTRAINT ck_parking_plate CHECK (CHAR_LENGTH(TRIM(license_plate)) > 0),
    CONSTRAINT ck_parking_status CHECK (status IN ('PENDING', 'ACTIVE', 'REJECTED', 'REVOKED', 'CANCELLED')),
    CONSTRAINT ck_parking_effective CHECK (
        (status IN ('ACTIVE', 'REVOKED') AND card_number IS NOT NULL
          AND CHAR_LENGTH(TRIM(card_number)) > 0 AND valid_from IS NOT NULL)
        OR (status IN ('PENDING', 'REJECTED', 'CANCELLED') AND card_number IS NULL AND valid_from IS NULL)),
    CONSTRAINT ck_parking_review CHECK (
        (status IN ('ACTIVE', 'REVOKED', 'REJECTED') AND reviewed_by_account_id IS NOT NULL AND reviewed_at IS NOT NULL)
        OR (status IN ('PENDING', 'CANCELLED') AND reviewed_by_account_id IS NULL
          AND reviewed_at IS NULL AND review_reason IS NULL)),
    CONSTRAINT ck_parking_rejection CHECK (status <> 'REJECTED'
        OR (review_reason IS NOT NULL AND CHAR_LENGTH(TRIM(review_reason)) > 0)),
    CONSTRAINT ck_parking_revocation CHECK (
        (status = 'REVOKED' AND valid_to IS NOT NULL AND valid_to >= valid_from
          AND revoked_by_account_id IS NOT NULL AND revoked_at IS NOT NULL
          AND revoke_reason IS NOT NULL AND CHAR_LENGTH(TRIM(revoke_reason)) > 0)
        OR (status <> 'REVOKED' AND valid_to IS NULL AND revoked_by_account_id IS NULL
          AND revoked_at IS NULL AND revoke_reason IS NULL)),
    INDEX ix_parking_household_dates (household_id, status, valid_from, valid_to),
    INDEX ix_parking_queue (status, card_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
