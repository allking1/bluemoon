-- Migration: V1__create_identity.sql
-- Module: Identity (person, app_role, user_account, user_role, account_verification_request)

CREATE TABLE person (
    person_id BIGINT NOT NULL AUTO_INCREMENT,
    full_name VARCHAR(200) NOT NULL,
    date_of_birth DATE NULL,
    gender VARCHAR(16) NULL,
    identity_number VARCHAR(32) NULL,
    phone_number VARCHAR(32) NULL,
    email VARCHAR(254) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (person_id),
    CONSTRAINT uq_person_identity UNIQUE (identity_number),
    CONSTRAINT ck_person_name CHECK (CHAR_LENGTH(TRIM(full_name)) > 0),
    CONSTRAINT ck_person_identity CHECK (identity_number IS NULL OR CHAR_LENGTH(TRIM(identity_number)) > 0),
    CONSTRAINT ck_person_gender CHECK (gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER', 'UNSPECIFIED')),
    CONSTRAINT ck_person_version CHECK (version >= 0),
    INDEX ix_person_name (full_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE app_role (
    role_id BIGINT NOT NULL AUTO_INCREMENT,
    role_code VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    role_name VARCHAR(100) NOT NULL,
    PRIMARY KEY (role_id),
    CONSTRAINT uq_role_code UNIQUE (role_code),
    CONSTRAINT ck_role_code CHECK (role_code IN ('ADMIN', 'MANAGER', 'ACCOUNTANT', 'USER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO app_role (role_code, role_name) VALUES
('ADMIN', 'Quản trị viên'),
('MANAGER', 'Ban quản lý'),
('ACCOUNTANT', 'Kế toán'),
('USER', 'Cư dân');

CREATE TABLE user_account (
    account_id BIGINT NOT NULL AUTO_INCREMENT,
    person_id BIGINT NULL,
    username VARCHAR(64) NOT NULL,
    password VARCHAR(255) NOT NULL,
    status VARCHAR(24) NOT NULL,
    failed_login_count INT NOT NULL DEFAULT 0,
    locked_until DATETIME(6) NULL,
    credentials_version BIGINT NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (account_id),
    CONSTRAINT uq_account_username UNIQUE (username),
    CONSTRAINT uq_account_person UNIQUE (person_id),
    CONSTRAINT fk_account_person FOREIGN KEY (person_id) REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT ck_account_username CHECK (CHAR_LENGTH(TRIM(username)) > 0),
    CONSTRAINT ck_account_password CHECK (CHAR_LENGTH(password) > 0),
    CONSTRAINT ck_account_status CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'DISABLED')),
    CONSTRAINT ck_account_active_person CHECK (status <> 'ACTIVE' OR person_id IS NOT NULL),
    CONSTRAINT ck_account_versions CHECK (failed_login_count >= 0 AND credentials_version >= 0 AND version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE user_role (
    account_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    assigned_by_account_id BIGINT NULL,
    assigned_at DATETIME(6) NOT NULL,
    PRIMARY KEY (account_id, role_id),
    CONSTRAINT fk_user_role_account FOREIGN KEY (account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_user_role_role FOREIGN KEY (role_id) REFERENCES app_role (role_id) ON DELETE RESTRICT,
    CONSTRAINT fk_user_role_actor FOREIGN KEY (assigned_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE account_verification_request (
    request_id BIGINT NOT NULL AUTO_INCREMENT,
    account_id BIGINT NOT NULL,
    claimed_full_name VARCHAR(200) NOT NULL,
    claimed_unit_code VARCHAR(40) NULL,
    status VARCHAR(16) NOT NULL,
    matched_person_id BIGINT NULL,
    evidence_ref VARCHAR(255) NULL,
    review_reason VARCHAR(255) NULL,
    submitted_at DATETIME(6) NOT NULL,
    reviewed_at DATETIME(6) NULL,
    reviewed_by_account_id BIGINT NULL,
    pending_account_id BIGINT GENERATED ALWAYS AS (CASE WHEN status = 'PENDING' THEN account_id ELSE NULL END) STORED,
    PRIMARY KEY (request_id),
    CONSTRAINT uq_verification_pending UNIQUE (pending_account_id),
    CONSTRAINT fk_verification_account FOREIGN KEY (account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT fk_verification_person FOREIGN KEY (matched_person_id) REFERENCES person (person_id) ON DELETE RESTRICT,
    CONSTRAINT fk_verification_reviewer FOREIGN KEY (reviewed_by_account_id) REFERENCES user_account (account_id) ON DELETE RESTRICT,
    CONSTRAINT ck_verification_name CHECK (CHAR_LENGTH(TRIM(claimed_full_name)) > 0),
    CONSTRAINT ck_verification_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_verification_review CHECK (
        (status = 'PENDING' AND matched_person_id IS NULL AND reviewed_at IS NULL
            AND reviewed_by_account_id IS NULL AND evidence_ref IS NULL AND review_reason IS NULL)
        OR (status = 'APPROVED' AND matched_person_id IS NOT NULL AND reviewed_at IS NOT NULL
            AND reviewed_by_account_id IS NOT NULL AND evidence_ref IS NOT NULL AND review_reason IS NOT NULL)
        OR (status = 'REJECTED' AND matched_person_id IS NULL AND reviewed_at IS NOT NULL
            AND reviewed_by_account_id IS NOT NULL AND review_reason IS NOT NULL)
    ),
    CONSTRAINT ck_verification_reason CHECK (review_reason IS NULL OR CHAR_LENGTH(TRIM(review_reason)) > 0),
    CONSTRAINT ck_verification_evidence CHECK (evidence_ref IS NULL OR CHAR_LENGTH(TRIM(evidence_ref)) > 0),
    CONSTRAINT ck_verification_time CHECK (reviewed_at IS NULL OR reviewed_at >= submitted_at),
    INDEX ix_verification_queue (status, submitted_at, request_id),
    INDEX ix_verification_account (account_id, submitted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
