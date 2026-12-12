-- Transfers (ADR 27): the business record of a transfer and its status, which changes over time.
-- The ledger stays append-only; a transfer points to the ledger transaction that moved the money.
--
-- Status machine: PENDING -> AUTHORIZED -> COMPLETED -> REVERSED, and PENDING/AUTHORIZED -> FAILED.
CREATE TABLE transfers (
    id                    UUID           PRIMARY KEY,
    payer_account_id      UUID           NOT NULL,
    payee_account_id      UUID           NOT NULL,
    amount                NUMERIC(19, 2) NOT NULL,
    description           VARCHAR(255),
    status                VARCHAR(20)    NOT NULL,
    ledger_transaction_id UUID,
    failure_reason        VARCHAR(50),
    created_at            TIMESTAMPTZ    NOT NULL,
    updated_at            TIMESTAMPTZ    NOT NULL,

    CONSTRAINT fk_transfers_payer              FOREIGN KEY (payer_account_id)      REFERENCES accounts (id),
    CONSTRAINT fk_transfers_payee              FOREIGN KEY (payee_account_id)      REFERENCES accounts (id),
    CONSTRAINT fk_transfers_ledger_transaction FOREIGN KEY (ledger_transaction_id) REFERENCES ledger_transactions (id),
    CONSTRAINT uk_transfers_ledger_transaction UNIQUE (ledger_transaction_id),
    CONSTRAINT chk_transfers_amount            CHECK (amount > 0),
    CONSTRAINT chk_transfers_accounts          CHECK (payer_account_id <> payee_account_id),
    CONSTRAINT chk_transfers_status            CHECK (status IN ('PENDING', 'AUTHORIZED', 'COMPLETED', 'FAILED', 'REVERSED')),
    -- Money moved if and only if the status says so.
    CONSTRAINT chk_transfers_ledger_transaction CHECK (
        (status IN ('COMPLETED', 'REVERSED')) = (ledger_transaction_id IS NOT NULL)),
    CONSTRAINT chk_transfers_failure_reason    CHECK ((status = 'FAILED') = (failure_reason IS NOT NULL))
);

-- Transfers made before this migration keep their ids: the ledger transaction id was the transfer
-- id returned by the API, so stored links and idempotent replays stay valid.
INSERT INTO transfers (id, payer_account_id, payee_account_id, amount, description, status,
                       ledger_transaction_id, created_at, updated_at)
SELECT id, source_account_id, destination_account_id, amount, description, 'COMPLETED',
       id, created_at, created_at
FROM ledger_transactions
WHERE type = 'TRANSFER';
