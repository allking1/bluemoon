INSERT INTO user_role (account_id, role_id, assigned_by_account_id, assigned_at)
SELECT ?, role_id, NULL, UTC_TIMESTAMP(6)
FROM app_role
WHERE role_code = ?;
