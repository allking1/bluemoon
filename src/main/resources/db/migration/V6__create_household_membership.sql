-- Migration: V6__create_household_membership.sql
-- Module: Residency (household and effective-dated household membership)

CREATE TABLE household (
    household_id BIGINT NOT NULL AUTO_INCREMENT,
    household_code VARCHAR(40) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_by_account_id BIGINT NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (household_id),
    CONSTRAINT uq_household_code UNIQUE (household_code),
    CONSTRAINT fk_household_creator FOREIGN KEY (created_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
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

