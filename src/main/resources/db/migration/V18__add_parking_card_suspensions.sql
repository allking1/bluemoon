-- Migration: V18__add_parking_card_suspensions.sql
-- Module: residency (BM-024)
-- Nội dung: trạng thái tạm khóa và lịch sử khóa, mở lại thẻ gửi xe
-- Phụ thuộc: V14
ALTER TABLE parking_card
    ADD COLUMN suspended BIT(1) NOT NULL DEFAULT b'0',
    ADD CONSTRAINT ck_parking_suspension CHECK (suspended = b'0' OR status = 'ACTIVE');

CREATE TABLE parking_card_access_change (
    change_id BIGINT NOT NULL AUTO_INCREMENT,
    card_id BIGINT NOT NULL,
    suspended BIT(1) NOT NULL,
    actor_account_id BIGINT NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    PRIMARY KEY (change_id),
    CONSTRAINT fk_parking_change_card FOREIGN KEY (card_id) REFERENCES parking_card (card_id) ON DELETE CASCADE,
    CONSTRAINT fk_parking_change_actor FOREIGN KEY (actor_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_parking_change_reason CHECK (CHAR_LENGTH(TRIM(reason)) > 0),
    INDEX ix_parking_change_card (card_id, change_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
