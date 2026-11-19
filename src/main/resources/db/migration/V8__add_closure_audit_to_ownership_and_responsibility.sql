-- Migration: V8__add_closure_audit_to_ownership_and_responsibility.sql
-- Module: property (BM-007)
-- Nội dung: bổ sung thông tin người đóng và thời điểm đóng cho unit_ownership và billing_responsibility
-- Phụ thuộc: V1 (user_account), V5 (unit_ownership, billing_responsibility)

ALTER TABLE unit_ownership
    ADD COLUMN closed_by_account_id BIGINT NULL AFTER recorded_at,
    ADD COLUMN closed_at DATETIME(6) NULL AFTER closed_by_account_id,
    ADD CONSTRAINT fk_ownership_closer FOREIGN KEY (closed_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_ownership_closure_audit CHECK (
        (closed_by_account_id IS NULL AND closed_at IS NULL)
        OR (closed_by_account_id IS NOT NULL AND closed_at IS NOT NULL AND valid_to IS NOT NULL)
    );

ALTER TABLE billing_responsibility
    ADD COLUMN closed_by_account_id BIGINT NULL AFTER recorded_at,
    ADD COLUMN closed_at DATETIME(6) NULL AFTER closed_by_account_id,
    ADD CONSTRAINT fk_responsibility_closer FOREIGN KEY (closed_by_account_id)
        REFERENCES user_account (account_id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_responsibility_closure_audit CHECK (
        (closed_by_account_id IS NULL AND closed_at IS NULL)
        OR (closed_by_account_id IS NOT NULL AND closed_at IS NOT NULL AND valid_to IS NOT NULL)
    );
