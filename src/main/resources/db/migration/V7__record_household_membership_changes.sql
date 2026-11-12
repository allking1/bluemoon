-- Legacy V6 rows may already be ended/closed without audit metadata. Leave their
-- new fields NULL rather than inventing an actor or time for past changes.
ALTER TABLE household_membership
    ADD COLUMN ended_by_account_id BIGINT NULL,
    ADD COLUMN ended_at DATETIME(6) NULL,
    ADD CONSTRAINT fk_membership_ender FOREIGN KEY (ended_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT;

ALTER TABLE household
    ADD COLUMN closed_on DATE NULL,
    ADD COLUMN closed_by_account_id BIGINT NULL,
    ADD COLUMN closed_at DATETIME(6) NULL,
    ADD CONSTRAINT fk_household_closer FOREIGN KEY (closed_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT;
