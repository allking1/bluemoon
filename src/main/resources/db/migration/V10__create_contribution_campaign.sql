-- Migration: V10__create_contribution_campaign.sql
-- Module: contribution (BM-015)
-- Nội dung: tạo bảng contribution_campaign quản lý đợt đóng góp tự nguyện
-- Phụ thuộc: V1 (user_account)

CREATE TABLE contribution_campaign (
    campaign_id BIGINT NOT NULL AUTO_INCREMENT,
    campaign_code VARCHAR(40) NOT NULL,
    campaign_name VARCHAR(200) NOT NULL,
    description VARCHAR(500) NULL,
    starts_on DATE NOT NULL,
    ends_on DATE NULL,
    status VARCHAR(16) NOT NULL,
    created_by_account_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    opened_by_account_id BIGINT NULL,
    opened_at DATETIME(6) NULL,
    closed_by_account_id BIGINT NULL,
    closed_at DATETIME(6) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (campaign_id),
    CONSTRAINT uq_campaign_code UNIQUE (campaign_code),
    CONSTRAINT fk_campaign_creator FOREIGN KEY (created_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_campaign_opener FOREIGN KEY (opened_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_campaign_closer FOREIGN KEY (closed_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_campaign_code CHECK (CHAR_LENGTH(TRIM(campaign_code)) > 0),
    CONSTRAINT ck_campaign_name CHECK (CHAR_LENGTH(TRIM(campaign_name)) > 0),
    CONSTRAINT ck_campaign_description CHECK (description IS NULL OR CHAR_LENGTH(TRIM(description)) > 0),
    CONSTRAINT ck_campaign_dates CHECK (ends_on IS NULL OR ends_on > starts_on),
    CONSTRAINT ck_campaign_status CHECK (status IN ('DRAFT', 'OPEN', 'CLOSED')),
    CONSTRAINT ck_campaign_lifecycle CHECK (
        (status = 'DRAFT'
            AND opened_by_account_id IS NULL AND opened_at IS NULL
            AND closed_by_account_id IS NULL AND closed_at IS NULL)
        OR (status = 'OPEN'
            AND opened_by_account_id IS NOT NULL AND opened_at IS NOT NULL
            AND closed_by_account_id IS NULL AND closed_at IS NULL)
        OR (status = 'CLOSED'
            AND opened_by_account_id IS NOT NULL AND opened_at IS NOT NULL
            AND closed_by_account_id IS NOT NULL AND closed_at IS NOT NULL
            AND closed_at >= opened_at)
    ),
    CONSTRAINT ck_campaign_version CHECK (version >= 0),
    INDEX ix_campaign_status_dates (status, starts_on, ends_on)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
