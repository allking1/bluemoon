-- Migration: V15__add_quantity_source_to_fee_type.sql
-- Module: billing (BM-024)
-- Nội dung: cấu hình nguồn số lượng tự động cho loại phí gửi xe
-- Phụ thuộc: V12
ALTER TABLE fee_type
    ADD COLUMN quantity_source VARCHAR(32) NOT NULL DEFAULT 'MANUAL',
    ADD CONSTRAINT ck_fee_quantity_source
        CHECK (quantity_source IN ('MANUAL', 'HOUSEHOLD_MOTORBIKE', 'HOUSEHOLD_CAR')),
    ADD CONSTRAINT ck_fee_auto_quantity_method
        CHECK (quantity_source = 'MANUAL' OR calculation_method = 'QUANTITY_RATE'),
    ADD COLUMN active_auto_quantity_source VARCHAR(32) GENERATED ALWAYS AS
        (CASE WHEN is_active = 1 AND quantity_source <> 'MANUAL' THEN quantity_source ELSE NULL END) STORED,
    ADD CONSTRAINT uq_fee_active_auto_quantity_source UNIQUE (active_auto_quantity_source);
