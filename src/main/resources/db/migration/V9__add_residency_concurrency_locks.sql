-- Migration: V9__add_residency_concurrency_locks.sql
-- Module: residency (BM-008, BM-009)
-- Nội dung: tạo bảng residency_lock để tuần tự hóa ghi đồng thời theo Person/Unit giữa các hộ
-- Phụ thuộc: V6 (household_membership), V7 (household_occupancy)

CREATE TABLE residency_lock (
    lock_type VARCHAR(16) NOT NULL,
    target_id BIGINT NOT NULL,
    PRIMARY KEY (lock_type, target_id),
    CONSTRAINT ck_residency_lock_type CHECK (lock_type IN ('PERSON', 'UNIT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
