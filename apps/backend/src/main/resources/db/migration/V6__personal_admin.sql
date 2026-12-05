-- DayFlow Zero Schema Migration V6: Personal Admin & Financial Obligations (Phase 9)
-- Non-destructive additive migration; preserves V1-V5 tables and user data.
-- Monetary amounts are stored as exact decimal TEXT strings (BigDecimal scale 2)
-- rather than IEEE-754 REAL floats to prevent rounding drift.

CREATE TABLE financial_obligations (
    id                    TEXT PRIMARY KEY,
    recurrence_group_id   TEXT NOT NULL,
    name                  TEXT NOT NULL CHECK (length(trim(name)) > 0),
    category              TEXT NOT NULL CHECK (category IN (
                              'UTILITIES', 'HOUSING', 'TELECOM', 'CREDIT_CARD', 'LOAN_EMI',
                              'INSURANCE', 'MAINTENANCE', 'EDUCATION', 'TAX', 'HEALTHCARE', 'OTHER'
                          )),
    description           TEXT NOT NULL DEFAULT '',
    amount                TEXT NOT NULL,
    variable_amount       INTEGER NOT NULL DEFAULT 0 CHECK (variable_amount IN (0, 1)),
    currency              TEXT NOT NULL CHECK (length(currency) = 3),
    due_date              TEXT NOT NULL,
    billing_frequency     TEXT NOT NULL CHECK (billing_frequency IN (
                              'ONE_TIME', 'WEEKLY', 'MONTHLY', 'QUARTERLY', 'HALF_YEARLY', 'YEARLY'
                          )),
    status                TEXT NOT NULL DEFAULT 'UNPAID' CHECK (status IN (
                              'UNPAID', 'PARTIALLY_PAID', 'PAID', 'CANCELLED'
                          )),
    payment_method        TEXT NOT NULL DEFAULT '',
    provider              TEXT NOT NULL DEFAULT '',
    notes                 TEXT NOT NULL DEFAULT '',
    start_date            TEXT NOT NULL,
    end_date              TEXT,
    reminder_days_before  TEXT NOT NULL DEFAULT '3,1,0',
    remind_if_overdue     INTEGER NOT NULL DEFAULT 1 CHECK (remind_if_overdue IN (0, 1)),
    archived_at           TEXT,
    created_at            TEXT NOT NULL,
    updated_at            TEXT NOT NULL
);

-- Prevents duplicate recurrence generation for the same obligation series and due date
CREATE UNIQUE INDEX idx_obligations_unique_occurrence
    ON financial_obligations(recurrence_group_id, due_date)
    WHERE archived_at IS NULL AND status != 'CANCELLED';

CREATE INDEX idx_obligations_status_due ON financial_obligations(status, due_date) WHERE archived_at IS NULL;
CREATE INDEX idx_obligations_category   ON financial_obligations(category);
CREATE INDEX idx_obligations_currency   ON financial_obligations(currency);

-- Append-only payment history; corrections create explicit auditable rows
CREATE TABLE payment_records (
    id                     TEXT PRIMARY KEY,
    obligation_id          TEXT NOT NULL REFERENCES financial_obligations(id) ON DELETE RESTRICT,
    amount_paid            TEXT NOT NULL,
    currency               TEXT NOT NULL CHECK (length(currency) = 3),
    payment_date           TEXT NOT NULL,
    payment_method         TEXT NOT NULL DEFAULT '',
    transaction_reference  TEXT NOT NULL DEFAULT '',
    notes                  TEXT NOT NULL DEFAULT '',
    record_status          TEXT NOT NULL DEFAULT 'RECORDED' CHECK (record_status IN (
                               'RECORDED', 'REVERSED', 'CORRECTION'
                           )),
    corrects_payment_id    TEXT REFERENCES payment_records(id) ON DELETE RESTRICT,
    idempotency_key        TEXT,
    created_at             TEXT NOT NULL
);

CREATE INDEX idx_payments_obligation ON payment_records(obligation_id, payment_date DESC);
CREATE INDEX idx_payments_date       ON payment_records(payment_date DESC);
CREATE UNIQUE INDEX idx_payments_idempotency
    ON payment_records(obligation_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE TABLE subscriptions (
    id                 TEXT PRIMARY KEY,
    name               TEXT NOT NULL CHECK (length(trim(name)) > 0),
    provider           TEXT NOT NULL DEFAULT '',
    category           TEXT NOT NULL DEFAULT 'SOFTWARE' CHECK (category IN (
                           'STREAMING', 'MUSIC', 'CLOUD_STORAGE', 'SOFTWARE',
                           'MEMBERSHIP', 'DOMAIN_HOSTING', 'NEWS_MEDIA', 'OTHER'
                       )),
    amount             TEXT NOT NULL,
    currency           TEXT NOT NULL CHECK (length(currency) = 3),
    billing_cycle      TEXT NOT NULL CHECK (billing_cycle IN (
                           'WEEKLY', 'MONTHLY', 'QUARTERLY', 'HALF_YEARLY', 'YEARLY'
                       )),
    start_date         TEXT NOT NULL,
    next_billing_date  TEXT NOT NULL,
    renewal_date       TEXT NOT NULL,
    auto_renewal       INTEGER NOT NULL DEFAULT 1 CHECK (auto_renewal IN (0, 1)),
    payment_method     TEXT NOT NULL DEFAULT '',
    status             TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'CANCELLED', 'ARCHIVED')),
    cancelled_at       TEXT,
    archived_at        TEXT,
    notes              TEXT NOT NULL DEFAULT '',
    last_reviewed_at   TEXT,
    created_at         TEXT NOT NULL,
    updated_at         TEXT NOT NULL
);

CREATE INDEX idx_subscriptions_status_renewal ON subscriptions(status, next_billing_date);
CREATE INDEX idx_subscriptions_currency       ON subscriptions(currency);
