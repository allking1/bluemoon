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

ALTER TABLE household_membership
    ADD COLUMN origin_change_id BIGINT NULL,
    ADD CONSTRAINT fk_membership_origin_change FOREIGN KEY (origin_change_id)
        REFERENCES household_change (change_id) ON DELETE RESTRICT;
