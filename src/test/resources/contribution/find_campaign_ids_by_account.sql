SELECT campaign_id
FROM contribution_campaign
WHERE created_by_account_id = ?
   OR opened_by_account_id = ?
   OR closed_by_account_id = ?;
