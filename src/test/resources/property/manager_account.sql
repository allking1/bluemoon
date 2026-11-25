INSERT INTO person (person_id, full_name, created_at)
VALUES (910006, 'BM006 Test Manager', UTC_TIMESTAMP(6));

INSERT INTO user_account (account_id, person_id, username, password, status, created_at)
VALUES (910006, 910006, 'bm006_repo_test', 'fixture-not-login', 'ACTIVE', UTC_TIMESTAMP(6));