-- Idempotency keys for /v1 mutating requests (scoped per product)

CREATE TABLE idempotency_key (
    product_id      uuid NOT NULL REFERENCES product (id),
    key             text NOT NULL,
    method          text NOT NULL,
    path            text NOT NULL,
    request_hash    text NOT NULL,
    response_status integer NOT NULL,
    response_body   text NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    expires_at      timestamptz NOT NULL,
    PRIMARY KEY (product_id, key)
);

CREATE INDEX idx_idempotency_key_expires_at ON idempotency_key (expires_at);
