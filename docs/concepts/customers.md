# Customers & ULID

Keshier maintains a **single global customer directory** shared across all your products. A customer represents either an individual (B2C) or the billing owner of an organization (B2B).

---

## Why Keshier Generates the ULID

When a user signs up in any of your products, that product does **not** invent a billing ID. Instead, Keshier generates a **26-character ULID** (Universally Unique Lexicographically Sortable Identifier) and binds it to the customer's normalized lowercase email address.

This guarantees that:

- One person has **the exact same billing identity** across all your products.
- One customer record (and saved payment method) in the payment provider can serve multiple products.
- Duplicate customers for the same email are prevented at the database level (`UNIQUE (email)`).

---

## Integration Flow

![Customer ULID Integration Flow](../assets/diagrams/customer-ulid-flow.svg)

1. When a user registers or starts a purchase, your backend calls `POST /v1/customers` with their email.
2. `POST /v1/customers` is **idempotent**: if a customer with that email already exists, Keshier returns the existing ULID; otherwise, it creates a new customer and returns the new ULID.
3. Your product saves that ULID on its own `users` (or `organizations`) table as a unique, indexed column and uses it for all future calls (`checkout-sessions`, `subscriptions`, `entitlements`).

!!! note "ULIDs are not secrets"
    A customer ULID is an identifier, not a credential. Access to customer data is protected by your product's `Authorization: Bearer <api_key>` header and product scoping.

---

## Email Normalization & Identity

- Emails are always trimmed and normalized to **lowercase** before lookup or storage.
- Email is the canonical identity — Keshier does not perform automatic account merges.
- You can update a customer's email, name, tax ID (`taxId`), or country at any time via `PATCH /v1/customers/{id}`.

---

## Provider Customer Mapping

When a customer initiates their first checkout on a given provider account (e.g., `stripe/main`), Keshier automatically:

1. Checks `customer_provider_ref` for `(customer_id, provider_account_id)`.
2. If not found, calls `provider.ensureCustomer(...)` to create the customer in the provider.
3. Saves the mapping `(customer_id, provider_account_id, provider_customer_id)` so future checkouts reuse the same provider customer.

Your product never needs to know or store `cus_...` IDs from Stripe or any other provider.
