INSERT INTO unit (
    unit_code, floor_number, unit_type, billable_area_m2, status,
    activated_at, created_by_account_id, version, created_at
) VALUES (
    'TEST-BAD-ACTIVE', 1, 'APARTMENT', 75.50, 'ACTIVE',
    NULL, 910006, 0, UTC_TIMESTAMP(6)
);