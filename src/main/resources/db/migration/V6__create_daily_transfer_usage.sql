-- Daily transfer limit (ADR 29): how much each account has sent per calendar day in
-- America/Sao_Paulo. The row is locked before the accounts, so two concurrent transfers cannot
-- both fit in the same remaining limit.
CREATE TABLE daily_transfer_usage (
    account_id  UUID           NOT NULL,
    usage_date  DATE           NOT NULL,
    amount_used NUMERIC(19, 2) NOT NULL DEFAULT 0,

    CONSTRAINT pk_daily_transfer_usage         PRIMARY KEY (account_id, usage_date),
    CONSTRAINT fk_daily_transfer_usage_account FOREIGN KEY (account_id) REFERENCES accounts (id),
    CONSTRAINT chk_daily_transfer_usage_amount CHECK (amount_used >= 0)
);

-- Transfers made before this migration count too, so the reconciliation holds for every day.
INSERT INTO daily_transfer_usage (account_id, usage_date, amount_used)
SELECT payer_account_id, (created_at AT TIME ZONE 'America/Sao_Paulo')::date, sum(amount)
FROM transfers
WHERE status <> 'FAILED'
GROUP BY payer_account_id, (created_at AT TIME ZONE 'America/Sao_Paulo')::date;
