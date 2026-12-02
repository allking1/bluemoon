DELETE FROM residency_lock
WHERE lock_type = 'PERSON'
  AND target_id = ?;
