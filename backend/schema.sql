-- MediCare Pro Stage 7 PostgreSQL Schema
-- Multi-tenant organization & branch isolation with idempotent sync & append-only audit logs.

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

CREATE TABLE IF NOT EXISTS organizations (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_code        VARCHAR(32) NOT NULL UNIQUE,
    name            VARCHAR(160) NOT NULL,
    owner_uid       VARCHAR(128) NOT NULL,
    gstin           VARCHAR(30) DEFAULT '',
    contact_email   VARCHAR(160) DEFAULT '',
    contact_phone   VARCHAR(40) DEFAULT '',
    state_name      VARCHAR(80) DEFAULT 'Maharashtra',
    default_currency VARCHAR(10) DEFAULT 'INR',
    status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','SUSPENDED')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS branches (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id          UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    branch_code     VARCHAR(20) NOT NULL,
    branch_name     VARCHAR(120) NOT NULL,
    address         TEXT DEFAULT '',
    city            VARCHAR(80) DEFAULT '',
    state_name      VARCHAR(80) DEFAULT 'Maharashtra',
    pincode         VARCHAR(20) DEFAULT '',
    contact_number  VARCHAR(40) DEFAULT '',
    email           VARCHAR(160) DEFAULT '',
    gstin           VARCHAR(30) DEFAULT '',
    manager_name    VARCHAR(120) DEFAULT '',
    operating_hours VARCHAR(80) DEFAULT '09:00 AM - 10:00 PM',
    invoice_prefix  VARCHAR(30) NOT NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','INACTIVE')),
    is_primary      BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (org_id, branch_code)
);

CREATE TABLE IF NOT EXISTS org_members (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id              UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    user_uid            VARCHAR(128) NOT NULL,
    email               VARCHAR(160) DEFAULT '',
    display_name        VARCHAR(120) DEFAULT '',
    role                VARCHAR(30) NOT NULL CHECK (role IN ('OWNER','INVENTORY_MANAGER','PHARMACIST','CASHIER','ACCOUNTANT')),
    assigned_branch_ids UUID[] NOT NULL DEFAULT '{}',
    all_branches        BOOLEAN NOT NULL DEFAULT FALSE,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (org_id, user_uid)
);

CREATE TABLE IF NOT EXISTS catalog_medicines (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id              UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    name                VARCHAR(160) NOT NULL,
    generic_name        VARCHAR(160) DEFAULT '',
    hsn_code            VARCHAR(20) DEFAULT '',
    default_gst_percent NUMERIC(5,2) NOT NULL DEFAULT 12.00,
    min_stock_level     INT NOT NULL DEFAULT 10,
    version             INT NOT NULL DEFAULT 1,
    updated_by_uid      VARCHAR(128) NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS stock_transfers (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id                  UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    transfer_number         VARCHAR(64) NOT NULL UNIQUE,
    idempotency_key         VARCHAR(128) NOT NULL UNIQUE,
    source_branch_id        UUID NOT NULL REFERENCES branches(id),
    destination_branch_id   UUID NOT NULL REFERENCES branches(id),
    status                  VARCHAR(30) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT','REQUESTED','APPROVED','REJECTED','DISPATCHED','PARTIALLY_RECEIVED','RECEIVED','CANCELLED')),
    total_items             INT NOT NULL DEFAULT 0,
    total_requested_qty     INT NOT NULL DEFAULT 0,
    total_received_qty      INT NOT NULL DEFAULT 0,
    notes                   TEXT DEFAULT '',
    requested_by_uid        VARCHAR(128) NOT NULL,
    approved_by_uid         VARCHAR(128),
    dispatched_by_uid       VARCHAR(128),
    received_by_uid         VARCHAR(128),
    version                 INT NOT NULL DEFAULT 1,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (source_branch_id <> destination_branch_id)
);

CREATE TABLE IF NOT EXISTS sync_records (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id          UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    branch_id       UUID REFERENCES branches(id),
    entity_type     VARCHAR(40) NOT NULL,
    entity_key      VARCHAR(120) NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL UNIQUE,
    device_id       VARCHAR(120) NOT NULL,
    operation       VARCHAR(16) NOT NULL CHECK (operation IN ('CREATE','UPDATE','DELETE')),
    payload_json    JSONB NOT NULL,
    payload_hash    CHAR(64) NOT NULL,
    client_version  INT NOT NULL DEFAULT 1,
    updated_by_uid  VARCHAR(128) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_sync_records_org_updated ON sync_records (org_id, updated_at);
CREATE UNIQUE INDEX IF NOT EXISTS idx_sync_records_org_entity ON sync_records (org_id, entity_type, entity_key);

CREATE TABLE IF NOT EXISTS sync_conflicts (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id          UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    entity_type     VARCHAR(40) NOT NULL,
    entity_key      VARCHAR(120) NOT NULL,
    local_version   INT NOT NULL,
    cloud_version   INT NOT NULL,
    local_payload   JSONB NOT NULL,
    cloud_payload   JSONB NOT NULL,
    status          VARCHAR(30) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN','RESOLVED_LOCAL','RESOLVED_CLOUD','MERGED')),
    resolved_by_uid VARCHAR(128),
    resolution_note TEXT DEFAULT '',
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    resolved_at     TIMESTAMPTZ
);

-- Append-only organization audit log
CREATE TABLE IF NOT EXISTS audit_logs (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id      UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    branch_code VARCHAR(20) NOT NULL DEFAULT 'ORG',
    actor_uid   VARCHAR(128) NOT NULL,
    actor_role  VARCHAR(30) NOT NULL,
    module      VARCHAR(40) NOT NULL,
    action      VARCHAR(60) NOT NULL,
    summary     TEXT NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_audit_logs_org_created ON audit_logs (org_id, created_at DESC);

-- =========================================================================
-- Custom Billing, Dynamic UPI QR, 18-Digit Unlock Codes & Audit Trail
-- =========================================================================

CREATE TABLE IF NOT EXISTS billing_config (
    id                          INT PRIMARY KEY CHECK (id = 1),
    upi_id                      VARCHAR(160) NOT NULL DEFAULT '9096333822-1@okbizaxis',
    payee_name                  VARCHAR(120) NOT NULL DEFAULT 'Trendy Mobiles',
    contact_phone               VARCHAR(40) NOT NULL DEFAULT '+91 90963 33822',
    currency                    VARCHAR(10) NOT NULL DEFAULT 'INR' CHECK (currency = 'INR'),
    min_amount_paise            BIGINT NOT NULL DEFAULT 100 CHECK (min_amount_paise >= 100),
    lifetime_enabled            BOOLEAN NOT NULL DEFAULT TRUE,
    recurring_enabled           BOOLEAN NOT NULL DEFAULT TRUE,
    auto_renew_reminders        BOOLEAN NOT NULL DEFAULT TRUE,
    promo_enabled               BOOLEAN NOT NULL DEFAULT FALSE,
    free_trial_enabled          BOOLEAN NOT NULL DEFAULT FALSE,
    free_trial_days             INT NOT NULL DEFAULT 0 CHECK (free_trial_days BETWEEN 0 AND 90),
    reminder_days_before        INT NOT NULL DEFAULT 7 CHECK (reminder_days_before BETWEEN 1 AND 60),
    require_manual_renewal      BOOLEAN NOT NULL DEFAULT TRUE,
    app_lock_enabled            BOOLEAN NOT NULL DEFAULT TRUE,
    config_version              INT NOT NULL DEFAULT 1,
    updated_by_uid              VARCHAR(128) NOT NULL DEFAULT 'owner-setup',
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO billing_config (id) VALUES (1) ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS subscription_plans (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    plan_code           VARCHAR(48) NOT NULL UNIQUE,
    name                VARCHAR(120) NOT NULL,
    description         TEXT DEFAULT '',
    duration_days       INT NOT NULL CHECK (duration_days >= 0),
    is_lifetime         BOOLEAN NOT NULL DEFAULT FALSE,
    base_price_paise    BIGINT NOT NULL CHECK (base_price_paise >= 0),
    promo_price_paise   BIGINT CHECK (promo_price_paise IS NULL OR promo_price_paise >= 100),
    discount_percent    NUMERIC(5,2) NOT NULL DEFAULT 0.00 CHECK (discount_percent >= 0 AND discount_percent < 100),
    discount_amt_paise  BIGINT NOT NULL DEFAULT 0 CHECK (discount_amt_paise >= 0),
    is_promo_active     BOOLEAN NOT NULL DEFAULT FALSE,
    is_enabled          BOOLEAN NOT NULL DEFAULT TRUE,
    is_recurring        BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order          INT NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (NOT is_enabled OR base_price_paise >= 100)
);

INSERT INTO subscription_plans (plan_code, name, description, duration_days, is_lifetime, base_price_paise, is_enabled, is_recurring, sort_order)
VALUES
  ('MONTHLY_30D', '30 Days Plan', 'Full access for 30 days with auto-renew reminders', 30, FALSE, 19900, TRUE, TRUE, 1),
  ('QUARTERLY_3M', '3 Months Plan', 'Full access for 90 days', 90, FALSE, 49900, TRUE, TRUE, 2),
  ('HALF_YEARLY_6M', '6 Months Plan', 'Full access for 180 days', 180, FALSE, 129900, TRUE, TRUE, 3),
  ('YEARLY_1Y', '1 Year Plan', 'Full access for 365 days', 365, FALSE, 199900, TRUE, TRUE, 4),
  ('LIFETIME', 'Lifetime App Unlock', 'One-time permanent unlock', 0, TRUE, 1999900, TRUE, FALSE, 5),
  ('WEEKLY_7D', 'Weekly Plan (Disabled)', 'Optional 7-day plan — set valid price >= Rs 1 before enabling', 7, FALSE, 0, FALSE, TRUE, 6)
ON CONFLICT (plan_code) DO NOTHING;

CREATE TABLE IF NOT EXISTS subscription_orders (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_ref               VARCHAR(64) NOT NULL UNIQUE,
    plan_code               VARCHAR(48) NOT NULL,
    plan_name               VARCHAR(120) NOT NULL,
    duration_days           INT NOT NULL,
    is_lifetime             BOOLEAN NOT NULL,
    original_amount_paise   BIGINT NOT NULL CHECK (original_amount_paise >= 100),
    applied_discount_paise  BIGINT NOT NULL DEFAULT 0 CHECK (applied_discount_paise >= 0),
    exact_amount_paise      BIGINT NOT NULL CHECK (exact_amount_paise >= 100),
    currency                VARCHAR(10) NOT NULL DEFAULT 'INR' CHECK (currency = 'INR'),
    upi_id_snapshot         VARCHAR(160) NOT NULL,
    payee_name_snapshot     VARCHAR(120) NOT NULL,
    upi_uri_snapshot        TEXT NOT NULL,
    customer_uid            VARCHAR(128) NOT NULL,
    customer_name           VARCHAR(120) DEFAULT '',
    customer_phone          VARCHAR(40) DEFAULT '',
    customer_device_id      VARCHAR(128) DEFAULT '',
    utr_reference           VARCHAR(80) DEFAULT '',
    status                  VARCHAR(32) NOT NULL DEFAULT 'PENDING_PAYMENT'
        CHECK (status IN ('PENDING_PAYMENT','AWAITING_VERIFICATION','APPROVED','UNLOCKED','REJECTED','CANCELLED')),
    auto_renew_enabled      BOOLEAN NOT NULL DEFAULT FALSE,
    notes                   TEXT DEFAULT '',
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS activation_codes (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id                UUID NOT NULL REFERENCES subscription_orders(id) ON DELETE RESTRICT,
    order_ref               VARCHAR(64) NOT NULL,
    code_hash               CHAR(64) NOT NULL UNIQUE,
    masked_code             VARCHAR(32) NOT NULL,
    plan_name               VARCHAR(120) NOT NULL,
    duration_days           INT NOT NULL,
    is_lifetime             BOOLEAN NOT NULL,
    amount_paise            BIGINT NOT NULL CHECK (amount_paise >= 100),
    status                  VARCHAR(20) NOT NULL DEFAULT 'ISSUED'
        CHECK (status IN ('ISSUED','REDEEMED','REVOKED','EXPIRED')),
    issued_by_uid           VARCHAR(128) NOT NULL,
    issued_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    redeemed_by_device_id   VARCHAR(128) DEFAULT '',
    redeemed_at             TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS billing_audit_logs (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    action              VARCHAR(80) NOT NULL,
    actor_uid           VARCHAR(128) NOT NULL,
    actor_role          VARCHAR(30) NOT NULL,
    target_ref          VARCHAR(80) NOT NULL,
    old_value_summary   TEXT DEFAULT '',
    new_value_summary   TEXT DEFAULT '',
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_billing_audit_created ON billing_audit_logs (created_at DESC);

CREATE TABLE IF NOT EXISTS direct_licenses (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    license_key         VARCHAR(64) NOT NULL UNIQUE,
    license_type        VARCHAR(16) NOT NULL CHECK (license_type IN ('LIFETIME','RECURRING')),
    access_mode         VARCHAR(16) NOT NULL DEFAULT 'FULL_ACCESS' CHECK (access_mode IN ('FULL_ACCESS','READ_ONLY','REVOKED')),
    plan_code           VARCHAR(48) NOT NULL DEFAULT 'MONTHLY_30D',
    plan_name           VARCHAR(120) NOT NULL DEFAULT 'Direct Plan',
    duration_days       INT NOT NULL DEFAULT 30 CHECK (duration_days >= 0),
    billing_cycle_count INT NOT NULL DEFAULT 1 CHECK (billing_cycle_count >= 1),
    buyer_email         VARCHAR(160) NOT NULL,
    buyer_name          VARCHAR(120) DEFAULT '',
    buyer_phone         VARCHAR(40) DEFAULT '',
    owner_uid           VARCHAR(128) DEFAULT '',
    bound_device_id     VARCHAR(128) DEFAULT '',
    license_token       TEXT NOT NULL,
    token_hash          CHAR(64) NOT NULL UNIQUE,
    is_lifetime         BOOLEAN NOT NULL DEFAULT FALSE,
    activated_at_ms     BIGINT NOT NULL,
    expires_at_ms       BIGINT NOT NULL DEFAULT 0,
    notes               TEXT DEFAULT '',
    issued_by_uid       VARCHAR(128) NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_direct_licenses_buyer_email ON direct_licenses (LOWER(buyer_email), access_mode);
CREATE INDEX IF NOT EXISTS idx_direct_licenses_owner_uid ON direct_licenses (owner_uid);

