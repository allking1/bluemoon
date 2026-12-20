-- V17 blocks duplicate bank references on posted bank-transfer payments.
ALTER TABLE payment
    ADD COLUMN active_bank_reference VARCHAR(100) GENERATED ALWAYS AS (
        CASE
            WHEN status = 'POSTED' AND payment_method = 'BANK_TRANSFER'
                THEN UPPER(TRIM(bank_reference))
            ELSE NULL
        END
    ) STORED,
    ADD CONSTRAINT uq_payment_active_bank_reference UNIQUE (active_bank_reference);
