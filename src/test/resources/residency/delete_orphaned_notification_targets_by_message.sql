DELETE FROM notification_message_target
WHERE message_id = ?
  AND NOT EXISTS (
      SELECT 1 FROM notification_recipient r WHERE r.message_id = notification_message_target.message_id
  );
