-- Keshier MVP schema (PostgreSQL 17+, Flyway V1)
-- Referência: docs/01-modelagem.md

CREATE TABLE product (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    key        text NOT NULL UNIQUE,
    name       text NOT NULL,
    active     boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE provider_account (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    provider     text NOT NULL CHECK (provider IN ('stripe', 'paypal', 'pagseguro')),
    key          text NOT NULL,
    display_name text NOT NULL,
    country      text,
    secret_ref   text NOT NULL,
    active       boolean NOT NULL DEFAULT true,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    UNIQUE (provider, key)
);

CREATE TABLE plan (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id          uuid NOT NULL REFERENCES product (id),
    key                 text NOT NULL,
    name                text NOT NULL,
    segment             text NOT NULL CHECK (segment IN ('B2C', 'B2B')),
    billing_model       text NOT NULL CHECK (billing_model IN ('flat', 'per_seat')),
    group_key           text,
    features            jsonb NOT NULL DEFAULT '{"flags": {}, "limits": {}}'::jsonb,
    past_due_grace_days integer NOT NULL DEFAULT 0 CHECK (past_due_grace_days >= 0),
    active              boolean NOT NULL DEFAULT true,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    UNIQUE (product_id, key)
);

CREATE TABLE plan_price (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    plan_id             uuid NOT NULL REFERENCES plan (id),
    provider_account_id uuid NOT NULL REFERENCES provider_account (id),
    provider_price_id   text NOT NULL,
    currency            text NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    interval            text NOT NULL CHECK (interval IN ('day', 'week', 'month', 'year')),
    interval_count      integer NOT NULL DEFAULT 1 CHECK (interval_count > 0),
    amount_minor        bigint NOT NULL CHECK (amount_minor >= 0),
    active              boolean NOT NULL DEFAULT true,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    UNIQUE (provider_account_id, provider_price_id)
);

CREATE INDEX idx_plan_price_plan_active ON plan_price (plan_id) WHERE active = true;

CREATE TABLE api_client (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id  uuid NOT NULL REFERENCES product (id),
    name        text NOT NULL,
    key_prefix  text NOT NULL,
    key_hash    text NOT NULL UNIQUE,
    active      boolean NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE customer (
    id         text PRIMARY KEY CHECK (id ~ '^[0-9A-HJKMNP-TV-Z]{26}$'),
    email      text NOT NULL UNIQUE CHECK (email = lower(email)),
    name       text,
    tax_id     text,
    country    text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE customer_provider_ref (
    customer_id          text NOT NULL REFERENCES customer (id),
    provider_account_id  uuid NOT NULL REFERENCES provider_account (id),
    provider_customer_id text NOT NULL,
    created_at           timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (customer_id, provider_account_id),
    UNIQUE (provider_account_id, provider_customer_id)
);

CREATE TABLE subscription (
    id                   uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id          text NOT NULL REFERENCES customer (id),
    plan_id              uuid NOT NULL REFERENCES plan (id),
    plan_price_id        uuid NOT NULL REFERENCES plan_price (id),
    provider_account_id  uuid NOT NULL REFERENCES provider_account (id),
    provider_ref         text NOT NULL,
    status               text NOT NULL CHECK (status IN (
        'incomplete', 'trialing', 'active', 'past_due', 'paused', 'canceled', 'expired'
    )),
    quantity             integer NOT NULL DEFAULT 1 CHECK (quantity > 0),
    collection_method    text NOT NULL DEFAULT 'charge_automatically'
        CHECK (collection_method IN ('charge_automatically', 'send_invoice')),
    current_period_start timestamptz,
    current_period_end   timestamptz,
    trial_end            timestamptz,
    cancel_at_period_end boolean NOT NULL DEFAULT false,
    canceled_at          timestamptz,
    ended_at             timestamptz,
    source_event_at      timestamptz NOT NULL,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    UNIQUE (provider_account_id, provider_ref)
);

CREATE UNIQUE INDEX uq_subscription_customer_plan_live
    ON subscription (customer_id, plan_id)
    WHERE status IN ('active', 'trialing', 'past_due', 'paused');

CREATE INDEX idx_subscription_customer ON subscription (customer_id);

CREATE TABLE webhook_event (
    id                  bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    provider_account_id uuid NOT NULL REFERENCES provider_account (id),
    event_id            text NOT NULL,
    event_type          text NOT NULL,
    kind                text NOT NULL CHECK (kind IN (
        'CHECKOUT_COMPLETED', 'SUBSCRIPTION_CHANGED', 'PAYMENT_FAILED', 'IGNORED'
    )),
    resource_ref        text,
    payload             jsonb,
    provider_created_at timestamptz NOT NULL,
    status              text NOT NULL DEFAULT 'received' CHECK (status IN (
        'received', 'processed', 'failed', 'ignored'
    )),
    attempts            integer NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at     timestamptz NOT NULL DEFAULT now(),
    last_error          text,
    received_at         timestamptz NOT NULL DEFAULT now(),
    processed_at        timestamptz,
    UNIQUE (provider_account_id, event_id)
);

CREATE INDEX idx_webhook_event_pending
    ON webhook_event (next_attempt_at)
    WHERE status = 'received';
