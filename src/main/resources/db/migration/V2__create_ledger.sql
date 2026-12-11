-- The ledger: the source of truth for every money movement.
--
-- ledger_transactions is the "header" (what happened: a deposit or a transfer).
-- ledger_entries are the lines (one DEBIT and one CREDIT of the same amount per transaction).
-- Named "ledger_transactions" so it is never confused with a database transaction (@Transactional).

CREATE TABLE ledger_transactions (
    id                     UUID           PRIMARY KEY,
    type                   VARCHAR(20)    NOT NULL,
    amount                 NUMERIC(19, 2) NOT NULL,
    source_account_id      UUID           NOT NULL,
    destination_account_id UUID           NOT NULL,
    description            VARCHAR(255),
    created_at             TIMESTAMPTZ    NOT NULL DEFAULT now(),

    CONSTRAINT fk_ledger_transactions_source      FOREIGN KEY (source_account_id)      REFERENCES accounts (id),
    CONSTRAINT fk_ledger_transactions_destination FOREIGN KEY (destination_account_id) REFERENCES accounts (id),
    CONSTRAINT chk_ledger_transactions_type       CHECK (type IN ('DEPOSIT', 'TRANSFER')),
    CONSTRAINT chk_ledger_transactions_amount     CHECK (amount > 0),
    CONSTRAINT chk_ledger_transactions_accounts   CHECK (source_account_id <> destination_account_id)
);

CREATE TABLE ledger_entries (
    id             BIGINT         GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_id UUID           NOT NULL,
    account_id     UUID           NOT NULL,
    direction      VARCHAR(6)     NOT NULL,
    amount         NUMERIC(19, 2) NOT NULL,
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),

    CONSTRAINT fk_ledger_entries_transaction FOREIGN KEY (transaction_id) REFERENCES ledger_transactions (id),
    CONSTRAINT fk_ledger_entries_account     FOREIGN KEY (account_id)     REFERENCES accounts (id),
    CONSTRAINT chk_ledger_entries_direction  CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT chk_ledger_entries_amount     CHECK (amount > 0),
    -- At most one DEBIT and one CREDIT per transaction (double entry).
    CONSTRAINT uk_ledger_entries_transaction_direction UNIQUE (transaction_id, direction)
);

-- The account statement lists an account's entries, newest first.
CREATE INDEX idx_ledger_entries_account_created ON ledger_entries (account_id, created_at DESC, id DESC);

-- Immutability: ledger rows can be inserted and read, never changed or removed.
-- A mistake is fixed with a new, reversing transaction (a refund), never by editing history.
CREATE FUNCTION reject_ledger_changes() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Ledger is append-only: % on % is not allowed', TG_OP, TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_transactions_immutable
    BEFORE UPDATE OR DELETE ON ledger_transactions
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_changes();

CREATE TRIGGER trg_ledger_transactions_no_truncate
    BEFORE TRUNCATE ON ledger_transactions
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_changes();

CREATE TRIGGER trg_ledger_entries_immutable
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_changes();

CREATE TRIGGER trg_ledger_entries_no_truncate
    BEFORE TRUNCATE ON ledger_entries
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_changes();
