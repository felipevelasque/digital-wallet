-- Reversals (ADR 28): a reversal is a new ledger transaction in the opposite direction, never an
-- edit of the original. Changing a constraint is DDL; the immutability triggers guard rows only.
ALTER TABLE ledger_transactions DROP CONSTRAINT chk_ledger_transactions_type;
ALTER TABLE ledger_transactions ADD CONSTRAINT chk_ledger_transactions_type
    CHECK (type IN ('DEPOSIT', 'TRANSFER', 'REVERSAL'));

ALTER TABLE transfers ADD COLUMN reversal_transaction_id UUID;

ALTER TABLE transfers
    ADD CONSTRAINT fk_transfers_reversal_transaction
        FOREIGN KEY (reversal_transaction_id) REFERENCES ledger_transactions (id),
    ADD CONSTRAINT uk_transfers_reversal_transaction UNIQUE (reversal_transaction_id),
    ADD CONSTRAINT chk_transfers_reversal_transaction
        CHECK ((status = 'REVERSED') = (reversal_transaction_id IS NOT NULL));
