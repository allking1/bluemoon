SELECT message_id
FROM notification_message
WHERE reference_type = 'CONTRIBUTION_CAMPAIGN'
  AND reference_id = ?;
