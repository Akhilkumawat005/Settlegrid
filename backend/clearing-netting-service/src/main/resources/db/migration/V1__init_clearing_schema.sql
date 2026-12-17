CREATE TABLE clearing_instructions (
    id UUID PRIMARY KEY,
    saga_id UUID NOT NULL UNIQUE,
    correlation_id VARCHAR(128) NOT NULL,
    rail_type VARCHAR(32) NOT NULL,
    source_account_id UUID NOT NULL,
    target_account_id UUID NOT NULL,
    source_account_number VARCHAR(64) NOT NULL,
    target_account_number VARCHAR(64) NOT NULL,
    source_institution VARCHAR(32) NOT NULL,
    target_institution VARCHAR(32) NOT NULL,
    clearing_shard_index INT NOT NULL,
    amount NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    fee_amount NUMERIC(19, 4) NOT NULL DEFAULT 0.0000 CHECK (fee_amount >= 0),
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(32) NOT NULL,
    iso_msg_id VARCHAR(64) NOT NULL,
    pacs008_xml TEXT NOT NULL,
    pacs002_code VARCHAR(16),
    failure_reason VARCHAR(255),
    duplicate_callback_detected BOOLEAN NOT NULL DEFAULT FALSE,
    netting_batch_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_clearing_status_currency ON clearing_instructions(status, currency);
CREATE INDEX idx_clearing_batch ON clearing_instructions(netting_batch_id);

CREATE TABLE netting_batches (
    id UUID PRIMARY KEY,
    currency VARCHAR(3) NOT NULL,
    algorithm_used VARCHAR(48) NOT NULL,
    obligation_count INT NOT NULL,
    gross_volume NUMERIC(19, 4) NOT NULL,
    net_transfer_count INT NOT NULL,
    net_volume NUMERIC(19, 4) NOT NULL,
    liquidity_savings_pct NUMERIC(7, 4) NOT NULL,
    bilateral_transfer_count INT NOT NULL,
    bilateral_volume NUMERIC(19, 4) NOT NULL,
    zero_sum_verified BOOLEAN NOT NULL,
    ledger_journal_id UUID,
    executed_by VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE netting_settlement_legs (
    id UUID PRIMARY KEY,
    batch_id UUID NOT NULL REFERENCES netting_batches(id),
    payer_institution VARCHAR(32) NOT NULL,
    receiver_institution VARCHAR(32) NOT NULL,
    amount NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL
);

CREATE TABLE chaos_config (
    id VARCHAR(32) PRIMARY KEY,
    inject_timeout BOOLEAN NOT NULL DEFAULT FALSE,
    inject_rejection BOOLEAN NOT NULL DEFAULT FALSE,
    inject_duplicate_callback BOOLEAN NOT NULL DEFAULT FALSE,
    simulated_latency_ms INT NOT NULL DEFAULT 0,
    rejection_reason_code VARCHAR(16) NOT NULL DEFAULT 'AC04',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO chaos_config (id, inject_timeout, inject_rejection, inject_duplicate_callback, simulated_latency_ms, rejection_reason_code)
VALUES ('DEFAULT', FALSE, FALSE, FALSE, 0, 'AC04')
ON CONFLICT (id) DO NOTHING;

CREATE TABLE webhook_endpoints (
    id UUID PRIMARY KEY,
    owner_user_id UUID NOT NULL,
    target_url VARCHAR(512) NOT NULL,
    secret_ciphertext TEXT NOT NULL,
    secret_iv VARCHAR(64) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE webhook_deliveries (
    id UUID PRIMARY KEY,
    endpoint_id UUID NOT NULL REFERENCES webhook_endpoints(id),
    event_type VARCHAR(64) NOT NULL,
    correlation_id VARCHAR(128) NOT NULL,
    payload_json TEXT NOT NULL,
    signature_header VARCHAR(128) NOT NULL,
    http_status INT,
    status VARCHAR(24) NOT NULL,
    error_message VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
