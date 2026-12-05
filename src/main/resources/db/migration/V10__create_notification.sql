-- Migration: V10__create_notification.sql
-- Module: notification (BM-022)
-- Nội dung: tạo bảng notification_message, notification_message_target, notification_recipient
-- Phụ thuộc: V1 (user_account)

CREATE TABLE notification_message (
    message_id BIGINT NOT NULL AUTO_INCREMENT,
    source_type VARCHAR(16) NOT NULL,
    category VARCHAR(24) NOT NULL,
    priority VARCHAR(16) NOT NULL,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    target_type VARCHAR(24) NOT NULL,
    unit_audience VARCHAR(24) NULL,
    reference_type VARCHAR(40) NULL,
    reference_id BIGINT NULL,
    status VARCHAR(16) NOT NULL,
    created_by_account_id BIGINT NULL,
    published_by_account_id BIGINT NULL,
    published_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (message_id),
    CONSTRAINT fk_notif_msg_creator FOREIGN KEY (created_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_notif_msg_publisher FOREIGN KEY (published_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_notif_msg_source_type CHECK (source_type IN ('MANUAL', 'SYSTEM')),
    CONSTRAINT ck_notif_msg_category CHECK (
        category IN ('GENERAL', 'MAINTENANCE', 'VERIFICATION', 'BILLING', 'PAYMENT', 'CONTRIBUTION')
    ),
    CONSTRAINT ck_notif_msg_priority CHECK (priority IN ('NORMAL', 'IMPORTANT', 'URGENT')),
    CONSTRAINT ck_notif_msg_title CHECK (CHAR_LENGTH(TRIM(title)) > 0),
    CONSTRAINT ck_notif_msg_content CHECK (CHAR_LENGTH(TRIM(content)) > 0),
    CONSTRAINT ck_notif_msg_target_type CHECK (
        target_type IN ('ALL_ACTIVE_ACCOUNTS', 'BY_ROLE', 'BY_FLOOR', 'BY_UNIT', 'BY_HOUSEHOLD', 'SPECIFIC_ACCOUNTS')
    ),
    CONSTRAINT ck_notif_msg_unit_audience CHECK (
        (target_type IN ('BY_FLOOR', 'BY_UNIT')
            AND unit_audience IN ('RESIDENTS_ONLY', 'OWNERS_AND_BILLING', 'ALL_RELATED'))
        OR (target_type NOT IN ('BY_FLOOR', 'BY_UNIT') AND unit_audience IS NULL)
    ),
    CONSTRAINT ck_notif_msg_status CHECK (status IN ('DRAFT', 'PUBLISHED')),
    CONSTRAINT ck_notif_msg_publish_state CHECK (
        (status = 'DRAFT' AND published_at IS NULL AND published_by_account_id IS NULL)
        OR (status = 'PUBLISHED' AND published_at IS NOT NULL)
    ),
    CONSTRAINT ck_notif_msg_version CHECK (version >= 0),
    INDEX ix_notif_msg_manage (status, category, created_at, message_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE notification_message_target (
    target_id BIGINT NOT NULL AUTO_INCREMENT,
    message_id BIGINT NOT NULL,
    target_value VARCHAR(64) NOT NULL,
    PRIMARY KEY (target_id),
    CONSTRAINT uq_notif_target_val UNIQUE (message_id, target_value),
    CONSTRAINT fk_notif_target_msg FOREIGN KEY (message_id)
        REFERENCES notification_message (message_id) ON DELETE RESTRICT,
    CONSTRAINT ck_notif_target_val CHECK (CHAR_LENGTH(TRIM(target_value)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE notification_recipient (
    recipient_id BIGINT NOT NULL AUTO_INCREMENT,
    message_id BIGINT NOT NULL,
    recipient_account_id BIGINT NOT NULL,
    dedup_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    is_read BIT(1) NOT NULL DEFAULT b'0',
    read_at DATETIME(6) NULL,
    delivered_at DATETIME(6) NOT NULL,
    PRIMARY KEY (recipient_id),
    CONSTRAINT uq_notif_recipient_msg UNIQUE (message_id, recipient_account_id),
    CONSTRAINT uq_notif_recipient_dedup UNIQUE (recipient_account_id, dedup_key),
    CONSTRAINT fk_notif_recipient_msg FOREIGN KEY (message_id)
        REFERENCES notification_message (message_id) ON DELETE RESTRICT,
    CONSTRAINT fk_notif_recipient_account FOREIGN KEY (recipient_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_notif_recipient_dedup CHECK (dedup_key IS NULL OR CHAR_LENGTH(TRIM(dedup_key)) > 0),
    CONSTRAINT ck_notif_recipient_read_state CHECK (
        (is_read = 0 AND read_at IS NULL)
        OR (is_read = 1 AND read_at IS NOT NULL)
    ),
    INDEX ix_notif_inbox (recipient_account_id, is_read, delivered_at, recipient_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
