-- Migration: V7__create_household_occupancy.sql
-- Module: residency (BM-009)
-- Nội dung: tạo bảng household_occupancy, household_occupancy_change
-- Phụ thuộc: V1 (user_account), V4 (unit), V6 (household)

CREATE TABLE household_occupancy (
    occupancy_id BIGINT NOT NULL AUTO_INCREMENT,
    household_id BIGINT NOT NULL,
    unit_id BIGINT NOT NULL,
    valid_from DATE NOT NULL,
    valid_to DATE NULL,
    recorded_by_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    ended_by_account_id BIGINT NULL,
    ended_at DATETIME(6) NULL,
    origin_change_id BIGINT NULL,
    ended_by_change_id BIGINT NULL,
    active_household_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN valid_to IS NULL THEN household_id ELSE NULL END
    ) STORED,
    active_unit_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN valid_to IS NULL THEN unit_id ELSE NULL END
    ) STORED,
    PRIMARY KEY (occupancy_id),
    CONSTRAINT uq_occupancy_household_start UNIQUE (household_id, valid_from),
    CONSTRAINT uq_occupancy_active_household UNIQUE (active_household_id),
    CONSTRAINT uq_occupancy_active_unit UNIQUE (active_unit_id),
    CONSTRAINT fk_occupancy_household FOREIGN KEY (household_id)
        REFERENCES household (household_id) ON DELETE RESTRICT,
    CONSTRAINT fk_occupancy_unit FOREIGN KEY (unit_id)
        REFERENCES unit (unit_id) ON DELETE RESTRICT,
    CONSTRAINT fk_occupancy_recorder FOREIGN KEY (recorded_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_occupancy_ender FOREIGN KEY (ended_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_occupancy_dates CHECK (valid_to IS NULL OR valid_to > valid_from),
    INDEX ix_occupancy_household_dates (household_id, valid_from, valid_to),
    INDEX ix_occupancy_unit_dates (unit_id, valid_from, valid_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Source/target IDs are event snapshots: a cancelled future target is removed
-- from the occupancy table while its change event remains visible.
CREATE TABLE household_occupancy_change (
    change_id BIGINT NOT NULL AUTO_INCREMENT,
    household_id BIGINT NOT NULL,
    change_type VARCHAR(16) NOT NULL,
    effective_on DATE NOT NULL,
    source_occupancy_id BIGINT NULL,
    target_occupancy_id BIGINT NULL,
    recorded_by_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    cancelled_by_account_id BIGINT NULL,
    cancelled_at DATETIME(6) NULL,
    PRIMARY KEY (change_id),
    CONSTRAINT fk_occupancy_change_household FOREIGN KEY (household_id)
        REFERENCES household (household_id) ON DELETE RESTRICT,
    CONSTRAINT fk_occupancy_change_recorder FOREIGN KEY (recorded_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_occupancy_change_canceller FOREIGN KEY (cancelled_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_occupancy_change_type CHECK (
        (change_type = 'MOVE_IN' AND source_occupancy_id IS NULL AND target_occupancy_id IS NOT NULL)
        OR (change_type = 'TRANSFER' AND source_occupancy_id IS NOT NULL AND target_occupancy_id IS NOT NULL)
        OR (change_type = 'LEAVE' AND source_occupancy_id IS NOT NULL AND target_occupancy_id IS NULL)
    ),
    INDEX ix_occupancy_change_history (household_id, recorded_at, change_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE household_occupancy
    ADD CONSTRAINT fk_occupancy_origin_change FOREIGN KEY (origin_change_id)
        REFERENCES household_occupancy_change (change_id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_occupancy_end_change FOREIGN KEY (ended_by_change_id)
        REFERENCES household_occupancy_change (change_id) ON DELETE RESTRICT;
