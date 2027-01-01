CREATE TABLE users (
 id UUID PRIMARY KEY, full_name VARCHAR(80) NOT NULL, email VARCHAR(254) UNIQUE NOT NULL,
 password_hash VARCHAR(100) NOT NULL, role VARCHAR(8) NOT NULL CHECK(role IN ('USER','ADMIN')),
 created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE accounts (
 id UUID PRIMARY KEY, account_number VARCHAR(24) UNIQUE NOT NULL, user_id UUID NOT NULL REFERENCES users,
 currency VARCHAR(3) NOT NULL DEFAULT 'INR' CHECK(currency='INR'),
 balance_paise BIGINT NOT NULL CHECK(balance_paise BETWEEN 0 AND 9007199254740991),
 status VARCHAR(8) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','FROZEN')),
 version BIGINT NOT NULL DEFAULT 0, created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE transactions (
 id UUID PRIMARY KEY, idempotency_key VARCHAR(100) UNIQUE NOT NULL,
 from_account_id UUID NOT NULL REFERENCES accounts, to_account_id UUID NOT NULL REFERENCES accounts,
 amount_paise BIGINT NOT NULL CHECK(amount_paise>0), description VARCHAR(120) NOT NULL,
 channel VARCHAR(5) NOT NULL CHECK(channel IN ('WEB','UPI','API','CARD')), device_id VARCHAR(64) NOT NULL,
 geo_city VARCHAR(60) NOT NULL, status VARCHAR(16) NOT NULL CHECK(status IN ('COMPLETED','FLAGGED_REVIEW','BLOCKED','FAILED')),
 fraud_score INT NOT NULL CHECK(fraud_score BETWEEN 0 AND 100), fraud_reasons TEXT NOT NULL,
 scoring_mode VARCHAR(20) NOT NULL, reviewed_by UUID REFERENCES users, reviewed_at TIMESTAMP(6) WITH TIME ZONE,
 created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL, request_json TEXT NOT NULL, receipt TEXT NOT NULL,
 CHECK(from_account_id<>to_account_id)
);
CREATE INDEX outgoing ON transactions(from_account_id,created_at);
CREATE INDEX incoming ON transactions(to_account_id,created_at);
CREATE TABLE ledger_entries (
 id UUID PRIMARY KEY, transaction_id UUID NOT NULL REFERENCES transactions, account_id UUID NOT NULL REFERENCES accounts,
 entry_type VARCHAR(6) NOT NULL CHECK(entry_type IN ('DEBIT','CREDIT')), amount_paise BIGINT NOT NULL CHECK(amount_paise>0),
 balance_after_paise BIGINT NOT NULL CHECK(balance_after_paise>=0), created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
 UNIQUE(transaction_id,entry_type), UNIQUE(transaction_id,account_id)
);
CREATE TABLE audit_logs (
 id BIGINT PRIMARY KEY, event_type VARCHAR(32) NOT NULL, entity_id UUID NOT NULL,
 payload_json TEXT NOT NULL, prev_hash VARCHAR(64) NOT NULL, record_hash VARCHAR(64) NOT NULL,
 created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
CREATE TABLE audit_head (singleton INT PRIMARY KEY CHECK(singleton=1), last_id BIGINT NOT NULL, last_hash VARCHAR(64) NOT NULL);
INSERT INTO audit_head VALUES(1,0,'0000000000000000000000000000000000000000000000000000000000000000');
