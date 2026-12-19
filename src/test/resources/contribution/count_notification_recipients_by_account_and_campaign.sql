SELECT COUNT(*)
FROM notification_recipient r
JOIN notification_message m ON m.message_id = r.message_id
WHERE r.recipient_account_id = ?
  AND m.reference_type = 'CONTRIBUTION_CAMPAIGN'
  AND m.reference_id = ?;
