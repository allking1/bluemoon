INSERT INTO user_account (
    person_id,
    username,
    password,
    status,
    failed_login_count,
    credentials_version,
    version,
    created_at
)
VALUES (NULL, ?, ?, 'PENDING_VERIFICATION', 0, 0, 0, UTC_TIMESTAMP(6));
