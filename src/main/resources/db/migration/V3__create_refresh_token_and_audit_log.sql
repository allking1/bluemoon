-- Migration: V2__create_refresh_token_and_audit_log.sql
-- Module: Identity (refresh_token, audit_log)

CREATE TABLE refresh_token (
    refresh_token_id BIGINT NOT NULL AUTO_INCREMENT,
    account_id BIGINT NOT NULL,
    family_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    token_hash BINARY(32) NOT NULL,
    credentials_version BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    used_at DATETIME(6) NULL,
    revoked_at DATETIME(6) NULL,
    revoke_reason VARCHAR(64) NULL,
    open_family_id CHAR(36) GENERATED ALWAYS AS (CASE WHEN used_at IS NULL AND revoked_at IS NULL THEN family_id ELSE NULL END) STORED,
    PRIMARY KEY (refresh_token_id),
    CONSTRAINT uq_refresh_hash UNIQUE (token_hash),
    CONSTRAINT uq_refresh_open_family UNIQUE (open_family_id),
    CONSTRAINT fk_refresh_account FOREIGN KEY (account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_refresh_family CHECK (CHAR_LENGTH(TRIM(family_id)) = 36),
    CONSTRAINT ck_refresh_version CHECK (credentials_version >= 0),
    CONSTRAINT ck_refresh_expiry CHECK (expires_at > created_at),
    CONSTRAINT ck_refresh_used CHECK (used_at IS NULL OR (used_at >= created_at AND used_at < expires_at)),
    CONSTRAINT ck_refresh_revocation CHECK (
        (revoked_at IS NULL AND revoke_reason IS NULL)
        OR (revoked_at IS NOT NULL AND revoke_reason IS NOT NULL AND revoked_at >= created_at)
    ),
    CONSTRAINT ck_refresh_reason CHECK (revoke_reason IS NULL OR CHAR_LENGTH(TRIM(revoke_reason)) > 0),
    INDEX ix_refresh_account_family (account_id, family_id, created_at),
    INDEX ix_refresh_expiry (expires_at)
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
