CREATE TABLE accounts (
    id UUID PRIMARY KEY,
    account_number VARCHAR(64) NOT NULL UNIQUE,
    owner_user_id UUID,
    institution_code VARCHAR(32) NOT NULL,
    account_type VARCHAR(32) NOT NULL CHECK (
        account_type IN ('CUSTOMER', 'MERCHANT', 'SYSTEM_TREASURY', 'SYSTEM_CLEARING_SHARD', 'SYSTEM_FEE_SHARD')
    ),
    shard_index INT,
    currency VARCHAR(3) NOT NULL CHECK (currency IN ('USD', 'EUR', 'INR', 'GBP')),
    balance NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    reserved_balance NUMERIC(19, 4) NOT NULL DEFAULT 0.0000 CHECK (reserved_balance >= 0),
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_non_negative_external_balance CHECK (
        account_type IN ('SYSTEM_TREASURY', 'SYSTEM_CLEARING_SHARD', 'SYSTEM_FEE_SHARD') OR balance >= 0
    )
);

CREATE INDEX idx_accounts_owner ON accounts(owner_user_id);
CREATE INDEX idx_accounts_type_currency ON accounts(account_type, currency, shard_index);

CREATE TABLE journal_transactions (
    id UUID PRIMARY KEY,
    idempotency_key VARCHAR(128) NOT NULL UNIQUE,
    correlation_id VARCHAR(128) NOT NULL,
    saga_id UUID,
    entry_type VARCHAR(40) NOT NULL CHECK (
        entry_type IN ('FUNDING', 'RESERVATION', 'FINAL_SETTLEMENT', 'NETTING_BATCH', 'COMPENSATION_REVERSAL')
    ),
    currency VARCHAR(3) NOT NULL CHECK (currency IN ('USD', 'EUR', 'INR', 'GBP')),
    description VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_journal_saga_id ON journal_transactions(saga_id);
CREATE INDEX idx_journal_correlation ON journal_transactions(correlation_id);

CREATE TABLE ledger_postings (
    id UUID PRIMARY KEY,
    journal_id UUID NOT NULL REFERENCES journal_transactions(id),
    account_id UUID NOT NULL REFERENCES accounts(id),
    direction VARCHAR(6) NOT NULL CHECK (direction IN ('DEBIT', 'CREDIT')),
    amount NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL CHECK (currency IN ('USD', 'EUR', 'INR', 'GBP')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_postings_journal ON ledger_postings(journal_id);
CREATE INDEX idx_postings_account ON ledger_postings(account_id);

CREATE TABLE audit_logs (
    seq_num BIGINT NOT NULL UNIQUE,
    id UUID PRIMARY KEY,
    event_type VARCHAR(64) NOT NULL,
    actor_masked VARCHAR(128) NOT NULL,
    correlation_id VARCHAR(128) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    prev_hash VARCHAR(64) NOT NULL,
    chain_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE OR REPLACE FUNCTION prevent_immutable_mutation() RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Immutable financial table % cannot be modified or deleted', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_immutable_journals
    BEFORE UPDATE OR DELETE ON journal_transactions
    FOR EACH ROW EXECUTE FUNCTION prevent_immutable_mutation();

CREATE TRIGGER trg_immutable_postings
    BEFORE UPDATE OR DELETE ON ledger_postings
    FOR EACH ROW EXECUTE FUNCTION prevent_immutable_mutation();

CREATE TRIGGER trg_immutable_audits
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION prevent_immutable_mutation();
