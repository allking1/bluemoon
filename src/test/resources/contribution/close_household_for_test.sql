UPDATE household
SET status = 'CLOSED',
    closed_on = ?,
    closed_by_account_id = ?,
    closed_at = UTC_TIMESTAMP(6),
    version = version + 1
WHERE household_id = ?;
