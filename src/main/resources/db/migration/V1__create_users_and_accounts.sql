-- Users of the wallet. A CUSTOMER can send and receive money; a MERCHANT only receives.
CREATE TABLE users (
    id            UUID         PRIMARY KEY,
    name          VARCHAR(150) NOT NULL,
    document      VARCHAR(14)  NOT NULL,              -- CPF (11 digits) or CNPJ (14 digits), digits only
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,              -- BCrypt hash, never the plain password
    type          VARCHAR(20)  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uk_users_document UNIQUE (document),
    CONSTRAINT uk_users_email    UNIQUE (email),
    CONSTRAINT chk_users_type    CHECK (type IN ('CUSTOMER', 'MERCHANT'))
);

-- Accounts hold the materialized balance (the "sticky note").
-- The source of truth is the ledger (see V2); the balance is updated in the same
-- database transaction as the ledger entries.
CREATE TABLE accounts (
    id         UUID           PRIMARY KEY,
    user_id    UUID,
    type       VARCHAR(20)    NOT NULL,
    balance    NUMERIC(19, 2) NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ    NOT NULL DEFAULT now(),

    CONSTRAINT fk_accounts_user  FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT uk_accounts_user  UNIQUE (user_id),     -- one account per user
    CONSTRAINT chk_accounts_type CHECK (type IN ('USER', 'SYSTEM')),
    -- A USER account always has an owner; a SYSTEM account never does.
    CONSTRAINT chk_accounts_owner CHECK (
        (type = 'USER' AND user_id IS NOT NULL) OR (type = 'SYSTEM' AND user_id IS NULL)
    ),
    -- Last line of defense: a user's balance can never go negative,
    -- even if a bug slips through the application code.
    CONSTRAINT chk_accounts_balance CHECK (type = 'SYSTEM' OR balance >= 0)
);

-- The SYSTEM account represents "the outside world" (money coming in from banks, boletos...).
-- Deposits debit it and credit the user, so every movement still has two sides.
-- Its balance is negative: -1000 means 1000 has entered the wallet from outside.
INSERT INTO accounts (id, user_id, type, balance)
VALUES ('00000000-0000-0000-0000-000000000001', NULL, 'SYSTEM', 0);
