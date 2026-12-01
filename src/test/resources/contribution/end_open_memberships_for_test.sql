UPDATE household_membership
SET valid_to = ?,
    ended_by_account_id = ?,
    ended_at = UTC_TIMESTAMP(6)
WHERE household_id = ?
  AND valid_to IS NULL;
