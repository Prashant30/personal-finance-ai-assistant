CREATE TABLE transaction_sources (
    source_key TEXT NOT NULL PRIMARY KEY,
    display_name TEXT NOT NULL,
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO transaction_sources (source_key, display_name) VALUES ('demo', 'Bundled demo data');

CREATE TABLE transactions_v2 (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    source_key TEXT NOT NULL REFERENCES transaction_sources(source_key),
    external_id TEXT NOT NULL,
    posted_date TEXT NOT NULL,
    merchant TEXT NOT NULL,
    description TEXT NOT NULL,
    amount_cents INTEGER NOT NULL CHECK (amount_cents > 0),
    direction TEXT NOT NULL CHECK (direction IN ('DEBIT', 'CREDIT')),
    category TEXT NOT NULL,
    currency TEXT NOT NULL DEFAULT 'USD' CHECK (currency = 'USD'),
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (source_key, external_id)
);

INSERT INTO transactions_v2
    (id, source_key, external_id, posted_date, merchant, description, amount_cents,
     direction, category, currency, created_at)
SELECT id, 'demo', external_id, posted_date, merchant, description, amount_cents,
       direction, category, currency, created_at
FROM transactions;

DROP TABLE transactions;
ALTER TABLE transactions_v2 RENAME TO transactions;

CREATE INDEX idx_transactions_posted_date ON transactions(source_key, posted_date);
CREATE INDEX idx_transactions_category_date ON transactions(source_key, category, posted_date);
CREATE INDEX idx_transactions_merchant ON transactions(source_key, merchant);

CREATE TABLE csv_mapping_profiles (
    source_key TEXT NOT NULL REFERENCES transaction_sources(source_key),
    header_signature TEXT NOT NULL,
    amount_convention TEXT NOT NULL,
    date_format TEXT NOT NULL,
    updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (source_key, header_signature)
);

CREATE TABLE csv_mapping_profile_fields (
    source_key TEXT NOT NULL,
    header_signature TEXT NOT NULL,
    field_name TEXT NOT NULL,
    header_name TEXT NOT NULL,
    PRIMARY KEY (source_key, header_signature, field_name),
    FOREIGN KEY (source_key, header_signature)
        REFERENCES csv_mapping_profiles(source_key, header_signature)
        ON DELETE CASCADE
);
