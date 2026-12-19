SELECT DISTINCT message_id
FROM notification_recipient
WHERE recipient_account_id = ?;
