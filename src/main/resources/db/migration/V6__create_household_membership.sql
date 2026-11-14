-- Migration: V6__create_household_membership.sql
-- Module: residency (BM-008)
-- Nội dung: tạo bảng household, household_membership, household_change
-- Phụ thuộc: V1 (person, user_account)

CREATE TABLE household (
    household_id BIGINT NOT NULL AUTO_INCREMENT,
    household_code VARCHAR(40) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_by_account_id BIGINT NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    closed_on DATE NULL,
    closed_by_account_id BIGINT NULL,
    closed_at DATETIME(6) NULL,
    PRIMARY KEY (household_id),
    CONSTRAINT uq_household_code UNIQUE (household_code),
    CONSTRAINT fk_household_creator FOREIGN KEY (created_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_household_closer FOREIGN KEY (closed_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_household_code CHECK (CHAR_LENGTH(TRIM(household_code)) > 0),
    CONSTRAINT ck_household_status CHECK (status IN ('ACTIVE', 'CLOSED')),
    CONSTRAINT ck_household_version CHECK (version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Keep the original schedule and its cancellation after future membership rows
-- are removed. Membership IDs are snapshots, not FKs: a cancelled scheduled
-- role may be deleted before it ever becomes effective.
CREATE TABLE household_change (
    change_id BIGINT NOT NULL AUTO_INCREMENT,
    household_id BIGINT NOT NULL,
    change_type VARCHAR(20) NOT NULL,
    effective_on DATE NOT NULL,
    source_membership_id BIGINT NOT NULL,
    target_membership_id BIGINT NULL,
    source_person_id BIGINT NOT NULL,
    target_person_id BIGINT NULL,
    recorded_by_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    cancelled_by_account_id BIGINT NULL,
    cancelled_at DATETIME(6) NULL,
    active_source_membership_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN cancelled_at IS NULL THEN source_membership_id ELSE NULL END
    ) STORED,
    PRIMARY KEY (change_id),
    CONSTRAINT uq_household_change_active_source UNIQUE (active_source_membership_id),
    CONSTRAINT fk_household_change_household FOREIGN KEY (household_id)
        REFERENCES household (household_id) ON DELETE RESTRICT,
    CONSTRAINT fk_household_change_recorder FOREIGN KEY (recorded_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_household_change_canceller FOREIGN KEY (cancelled_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_household_change_type CHECK (
        (change_type = 'LEAVE' AND target_membership_id IS NULL AND target_person_id IS NULL)
        OR (change_type = 'HEAD_TRANSFER' AND target_membership_id IS NOT NULL
            AND target_person_id IS NOT NULL)
    ),
    INDEX ix_household_change_history (household_id, recorded_at, change_id)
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
    ended_by_account_id BIGINT NULL,
    ended_at DATETIME(6) NULL,
    origin_change_id BIGINT NULL,
    active_person_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN valid_to IS NULL THEN person_id ELSE NULL END
    ) STORED,
    active_head_household_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN valid_to IS NULL AND member_role = 'HEAD' THEN household_id ELSE NULL END
    ) STORED,
    PRIMARY KEY (membership_id),
    CONSTRAINT uq_membership_start UNIQUE (household_id, person_id, valid_from),
    CONSTRAINT uq_membership_active_person UNIQUE (active_person_id),
    CONSTRAINT uq_membership_active_head UNIQUE (active_head_household_id),
    CONSTRAINT fk_membership_household FOREIGN KEY (household_id)
        REFERENCES household (household_id) ON DELETE RESTRICT,
    CONSTRAINT fk_membership_person FOREIGN KEY (person_id)
        REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_membership_recorder FOREIGN KEY (recorded_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_membership_ender FOREIGN KEY (ended_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_membership_origin_change FOREIGN KEY (origin_change_id)
        REFERENCES household_change (change_id) ON DELETE RESTRICT,
    CONSTRAINT ck_membership_role CHECK (member_role IN ('HEAD', 'MEMBER')),
    CONSTRAINT ck_membership_dates CHECK (valid_to IS NULL OR valid_to > valid_from),
    CONSTRAINT ck_membership_relationship CHECK (
        (member_role = 'HEAD' AND relationship_to_head IS NULL)
        OR member_role = 'MEMBER'
    ),
    INDEX ix_membership_household_dates (household_id, valid_from, valid_to),
    INDEX ix_membership_person_dates (person_id, valid_from, valid_to),
    INDEX ix_membership_head_dates (household_id, member_role, valid_from, valid_to)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
