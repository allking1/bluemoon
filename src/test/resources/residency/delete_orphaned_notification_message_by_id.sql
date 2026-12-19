DELETE FROM notification_message
WHERE message_id = ?
  AND NOT EXISTS (
      SELECT 1 FROM notification_recipient r WHERE r.message_id = notification_message.message_id
  )
  AND NOT EXISTS (
      SELECT 1 FROM notification_message_target t WHERE t.message_id = notification_message.message_id
  );
