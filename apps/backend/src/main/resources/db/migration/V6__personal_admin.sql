-- DayFlow Zero Schema Migration V6: Personal Admin & Financial Obligations (Phase 9)
-- Never modify previously applied migrations (V1-V5).
-- All monetary amounts are stored as integer minor units with explicit ISO 4217 currency codes.

-- 1. Bills & Recurring Payments
CREATE TABLE admin_bills (
    id                    TEXT PRIMARY KEY,
    title                 TEXT NOT NULL CHECK (length(trim(title)) > 0),
    provider              TEXT NOT NULL DEFAULT '',
    category              TEXT NOT NULL DEFAULT 'UTILITIES',
    amount_minor          INTEGER NOT NULL CHECK (amount_minor >= 0),
    currency              TEXT NOT NULL CHECK (length(currency) = 3),
    billing_frequency     TEXT NOT NULL
                          CHECK (billing_frequency IN ('WEEKLY', 'MONTHLY', 'QUARTERLY', 'HALF_YEARLY', 'YEARLY', 'CUSTOM')),
    custom_interval_days  INTEGER CHECK (custom_interval_days IS NULL OR (custom_interval_days >= 1 AND custom_interval_days <= 3650)),
    billing_date          TEXT,
    due_date              TEXT NOT NULL,
    status                TEXT NOT NULL DEFAULT 'UPCOMING'
                          CHECK (status IN ('UPCOMING', 'PAID', 'CANCELLED')),
    payment_method        TEXT NOT NULL DEFAULT '',
    notes                 TEXT NOT NULL DEFAULT '',
    attachment_id         TEXT REFERENCES attachments(id) ON DELETE SET NULL,
    document_reference    TEXT NOT NULL DEFAULT '',
    linked_commitment_id  TEXT REFERENCES commitments(id) ON DELETE SET NULL,
    linked_reminder_id    TEXT REFERENCES reminders(id) ON DELETE SET NULL,
    archived_at           TEXT,
    created_at            TEXT NOT NULL,
    updated_at            TEXT NOT NULL
);

CREATE INDEX idx_admin_bills_due_status ON admin_bills(status, due_date) WHERE archived_at IS NULL;
CREATE INDEX idx_admin_bills_commitment ON admin_bills(linked_commitment_id) WHERE linked_commitment_id IS NOT NULL;
CREATE INDEX idx_admin_bills_reminder   ON admin_bills(linked_reminder_id) WHERE linked_reminder_id IS NOT NULL;

-- 2. Bill Payment History (Transactional audit trail; never initiates real payments)
CREATE TABLE admin_bill_payments (
    id                 TEXT PRIMARY KEY,
    bill_id            TEXT NOT NULL REFERENCES admin_bills(id) ON DELETE CASCADE,
    payment_date       TEXT NOT NULL,
    amount_paid_minor  INTEGER NOT NULL CHECK (amount_paid_minor >= 0),
    currency           TEXT NOT NULL CHECK (length(currency) = 3),
    reference_id       TEXT NOT NULL DEFAULT '',
    payment_method     TEXT NOT NULL DEFAULT '',
    notes              TEXT NOT NULL DEFAULT '',
    created_at         TEXT NOT NULL
);

CREATE INDEX idx_admin_bill_payments_bill_date ON admin_bill_payments(bill_id, payment_date DESC);

-- 3. Subscription Manager
CREATE TABLE admin_subscriptions (
    id                    TEXT PRIMARY KEY,
    name                  TEXT NOT NULL CHECK (length(trim(name)) > 0),
    provider              TEXT NOT NULL DEFAULT '',
    category              TEXT NOT NULL DEFAULT 'SOFTWARE',
    cost_minor            INTEGER NOT NULL CHECK (cost_minor >= 0),
    currency              TEXT NOT NULL CHECK (length(currency) = 3),
    billing_frequency     TEXT NOT NULL
                          CHECK (billing_frequency IN ('WEEKLY', 'MONTHLY', 'QUARTERLY', 'HALF_YEARLY', 'YEARLY', 'CUSTOM')),
    custom_interval_days  INTEGER CHECK (custom_interval_days IS NULL OR (custom_interval_days >= 1 AND custom_interval_days <= 3650)),
    start_date            TEXT NOT NULL,
    next_renewal_date     TEXT,
    cancellation_date     TEXT,
    auto_renew            INTEGER NOT NULL DEFAULT 1 CHECK (auto_renew IN (0, 1)),
    status                TEXT NOT NULL DEFAULT 'ACTIVE'
                          CHECK (status IN ('ACTIVE', 'CANCELLED')),
    website_url           TEXT NOT NULL DEFAULT '',
    notes                 TEXT NOT NULL DEFAULT '',
    linked_commitment_id  TEXT REFERENCES commitments(id) ON DELETE SET NULL,
    linked_reminder_id    TEXT REFERENCES reminders(id) ON DELETE SET NULL,
    archived_at           TEXT,
    created_at            TEXT NOT NULL,
    updated_at            TEXT NOT NULL
);

CREATE INDEX idx_admin_subscriptions_status_renewal ON admin_subscriptions(status, next_renewal_date) WHERE archived_at IS NULL;
CREATE INDEX idx_admin_subscriptions_commitment     ON admin_subscriptions(linked_commitment_id) WHERE linked_commitment_id IS NOT NULL;

-- 4. Insurance Manager (Sensitive policy_number is optional and never logged)
CREATE TABLE admin_insurance_policies (
    id                    TEXT PRIMARY KEY,
    policy_name           TEXT NOT NULL CHECK (length(trim(policy_name)) > 0),
    provider              TEXT NOT NULL DEFAULT '',
    policy_number         TEXT NOT NULL DEFAULT '',
    coverage_type         TEXT NOT NULL DEFAULT 'HEALTH'
                          CHECK (coverage_type IN ('HEALTH', 'VEHICLE', 'LIFE', 'TRAVEL', 'HOME', 'OTHER')),
    premium_minor         INTEGER NOT NULL CHECK (premium_minor >= 0),
    currency              TEXT NOT NULL CHECK (length(currency) = 3),
    start_date            TEXT NOT NULL,
    expiration_date       TEXT NOT NULL,
    renewal_frequency     TEXT NOT NULL DEFAULT 'YEARLY'
                          CHECK (renewal_frequency IN ('WEEKLY', 'MONTHLY', 'QUARTERLY', 'HALF_YEARLY', 'YEARLY', 'CUSTOM')),
    custom_interval_days  INTEGER CHECK (custom_interval_days IS NULL OR (custom_interval_days >= 1 AND custom_interval_days <= 3650)),
    status                TEXT NOT NULL DEFAULT 'ACTIVE'
                          CHECK (status IN ('ACTIVE', 'CANCELLED')),
    notes                 TEXT NOT NULL DEFAULT '',
    attachment_id         TEXT REFERENCES attachments(id) ON DELETE SET NULL,
    document_reference    TEXT NOT NULL DEFAULT '',
    linked_commitment_id  TEXT REFERENCES commitments(id) ON DELETE SET NULL,
    linked_reminder_id    TEXT REFERENCES reminders(id) ON DELETE SET NULL,
    archived_at           TEXT,
    created_at            TEXT NOT NULL,
    updated_at            TEXT NOT NULL,
    CHECK (expiration_date >= start_date)
);

CREATE INDEX idx_admin_insurance_expiration ON admin_insurance_policies(status, expiration_date) WHERE archived_at IS NULL;
CREATE INDEX idx_admin_insurance_commitment ON admin_insurance_policies(linked_commitment_id) WHERE linked_commitment_id IS NOT NULL;

-- 5. Warranty Tracker
CREATE TABLE admin_warranties (
    id                        TEXT PRIMARY KEY,
    product_name              TEXT NOT NULL CHECK (length(trim(product_name)) > 0),
    brand                     TEXT NOT NULL DEFAULT '',
    model                     TEXT NOT NULL DEFAULT '',
    serial_number             TEXT NOT NULL DEFAULT '',
    purchase_date             TEXT NOT NULL,
    purchase_price_minor      INTEGER CHECK (purchase_price_minor IS NULL OR purchase_price_minor >= 0),
    currency                  TEXT CHECK (currency IS NULL OR length(currency) = 3),
    warranty_start_date       TEXT NOT NULL,
    warranty_expiration_date  TEXT NOT NULL,
    seller                    TEXT NOT NULL DEFAULT '',
    attachment_id             TEXT REFERENCES attachments(id) ON DELETE SET NULL,
    receipt_reference         TEXT NOT NULL DEFAULT '',
    notes                     TEXT NOT NULL DEFAULT '',
    linked_reminder_id        TEXT REFERENCES reminders(id) ON DELETE SET NULL,
    archived_at               TEXT,
    created_at                TEXT NOT NULL,
    updated_at                TEXT NOT NULL,
    CHECK (warranty_expiration_date >= warranty_start_date)
);

CREATE INDEX idx_admin_warranties_expiration ON admin_warranties(warranty_expiration_date) WHERE archived_at IS NULL;
CREATE INDEX idx_admin_warranties_reminder   ON admin_warranties(linked_reminder_id) WHERE linked_reminder_id IS NOT NULL;

-- 6. Document Expiration Tracker (Sensitive document_number is optional and never logged)
CREATE TABLE admin_expiring_documents (
    id                  TEXT PRIMARY KEY,
    document_name       TEXT NOT NULL CHECK (length(trim(document_name)) > 0),
    document_category   TEXT NOT NULL DEFAULT 'OTHER'
                        CHECK (document_category IN ('DRIVING_LICENCE', 'PASSPORT', 'VEHICLE_REGISTRATION', 'IDENTITY', 'CERTIFICATE', 'MEMBERSHIP', 'OTHER')),
    issuing_authority   TEXT NOT NULL DEFAULT '',
    document_number     TEXT NOT NULL DEFAULT '',
    issue_date          TEXT,
    expiration_date     TEXT NOT NULL,
    attachment_id       TEXT REFERENCES attachments(id) ON DELETE SET NULL,
    document_reference  TEXT NOT NULL DEFAULT '',
    notes               TEXT NOT NULL DEFAULT '',
    linked_reminder_id  TEXT REFERENCES reminders(id) ON DELETE SET NULL,
    archived_at         TEXT,
    created_at          TEXT NOT NULL,
    updated_at          TEXT NOT NULL
);

CREATE INDEX idx_admin_documents_expiration ON admin_expiring_documents(expiration_date) WHERE archived_at IS NULL;
CREATE INDEX idx_admin_documents_reminder   ON admin_expiring_documents(linked_reminder_id) WHERE linked_reminder_id IS NOT NULL;
