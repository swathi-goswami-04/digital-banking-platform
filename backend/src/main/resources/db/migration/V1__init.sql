CREATE TABLE users (
  id uuid PRIMARY KEY,
  email varchar(255) NOT NULL UNIQUE,
  password_hash varchar(255),
  full_name varchar(255),
  kyc_status varchar(255),
  role varchar(255),
  created_at timestamptz
);
CREATE TABLE wallet (
  id uuid PRIMARY KEY,
  user_id uuid NOT NULL,
  balance numeric(19,2) NOT NULL CHECK (balance >= 0),   -- DB-level overdraft guard
  status varchar(255) NOT NULL
);
CREATE INDEX idx_wallet_user ON wallet(user_id);
CREATE TABLE ledger_entry (
  id uuid PRIMARY KEY,
  tx_ref varchar(255),
  type varchar(255),
  kind varchar(255),
  wallet_id uuid,
  amount numeric(19,2),
  created_at timestamptz
);
CREATE INDEX idx_ledger_wallet ON ledger_entry(wallet_id);
CREATE INDEX idx_ledger_txref ON ledger_entry(tx_ref);
CREATE TABLE idempotency_record (
  key varchar(255) PRIMARY KEY,
  user_id uuid,
  tx_ref varchar(255)
);
CREATE TABLE outbox_event (
  id uuid PRIMARY KEY,
  type varchar(255),
  payload text,
  published boolean NOT NULL,
  created_at timestamptz
);
CREATE INDEX idx_outbox_pending ON outbox_event(created_at) WHERE published = false;
CREATE TABLE recurring_payment (
  id uuid PRIMARY KEY,
  user_id uuid,
  from_wallet_id uuid,
  to_wallet_id uuid,
  amount numeric(38,2),
  interval_days integer NOT NULL,
  next_run timestamptz,
  active boolean NOT NULL
);
CREATE INDEX idx_recurring_due ON recurring_payment(next_run) WHERE active = true;
