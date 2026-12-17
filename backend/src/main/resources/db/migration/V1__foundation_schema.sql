-- Milestone 1 foundation schema: accounts, location, catalog, admin, outbox.
-- gen_random_uuid() is built into PostgreSQL 13+.

CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Enums ---------------------------------------------------------------------

CREATE TYPE account_type AS ENUM ('INDIVIDUAL', 'SHOP');
CREATE TYPE part_type AS ENUM ('LEFT_BUD', 'RIGHT_BUD', 'CASE', 'FULL_SET', 'ACCESSORY');
CREATE TYPE compat_confidence AS ENUM ('VERIFIED', 'LIKELY', 'UNVERIFIED', 'NOT_CROSS_COMPATIBLE');
CREATE TYPE shop_verification_status AS ENUM ('UNVERIFIED', 'PENDING', 'VERIFIED', 'REJECTED');

-- Location (geo module) -----------------------------------------------------

CREATE TABLE areas (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name        text NOT NULL UNIQUE,
    centre      geography(Point, 4326) NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX areas_centre_gix ON areas USING gist (centre);

-- Accounts (users + auth modules) -------------------------------------------

CREATE TABLE users (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    phone_e164          text NOT NULL UNIQUE,
    display_name        text,
    account_type        account_type NOT NULL DEFAULT 'INDIVIDUAL',
    preferred_language  text NOT NULL DEFAULT 'en' CHECK (preferred_language IN ('en', 'hi', 'kn')),
    area_id             uuid REFERENCES areas (id),
    location            geography(Point, 4326),
    status              text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'SUSPENDED', 'BANNED', 'DELETION_REQUESTED')),
    deletion_requested_at timestamptz,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX users_location_gix ON users USING gist (location);

CREATE TABLE devices (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    device_fingerprint  text NOT NULL,
    platform            text NOT NULL DEFAULT 'android',
    push_token          text,
    last_seen_at        timestamptz,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    UNIQUE (user_id, device_fingerprint)
);

CREATE TABLE refresh_tokens (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    device_id    uuid NOT NULL REFERENCES devices (id) ON DELETE CASCADE,
    token_hash   text NOT NULL UNIQUE,
    expires_at   timestamptz NOT NULL,
    revoked_at   timestamptz,
    replaced_by  uuid REFERENCES refresh_tokens (id),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX refresh_tokens_user_idx ON refresh_tokens (user_id);

CREATE TABLE shops (
    user_id              uuid PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    shop_name            text NOT NULL,
    address_text         text,
    location             geography(Point, 4326),
    opening_hours        jsonb NOT NULL DEFAULT '{}'::jsonb,
    brands               text[] NOT NULL DEFAULT '{}',
    verification_status  shop_verification_status NOT NULL DEFAULT 'UNVERIFIED',
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX shops_location_gix ON shops USING gist (location);

-- Compliance ----------------------------------------------------------------

CREATE TABLE consent_records (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    consent_type      text NOT NULL,          -- e.g. TERMS, PRIVACY, LOCATION
    document_version  text NOT NULL,
    language          text NOT NULL CHECK (language IN ('en', 'hi', 'kn')),
    granted_at        timestamptz NOT NULL DEFAULT now(),
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX consent_records_user_idx ON consent_records (user_id);

-- Catalog -------------------------------------------------------------------

CREATE TABLE brands (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name        text NOT NULL UNIQUE,
    slug        text NOT NULL UNIQUE,
    logo_url    text,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE product_families (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    brand_id    uuid NOT NULL REFERENCES brands (id),
    name        text NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (brand_id, name)
);

CREATE TABLE models (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id        uuid NOT NULL REFERENCES product_families (id),
    name             text NOT NULL,
    generation       text,
    variant          text,
    confidence       compat_confidence NOT NULL DEFAULT 'UNVERIFIED',
    available_parts  part_type[] NOT NULL DEFAULT '{LEFT_BUD,RIGHT_BUD,CASE,FULL_SET}',
    pairing_steps    jsonb NOT NULL DEFAULT '{}'::jsonb,   -- {"en": [...], "hi": [...], "kn": [...]}
    photo_url        text,
    merged_into      uuid REFERENCES models (id),
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX models_family_idx ON models (family_id);
CREATE INDEX models_name_trgm ON models USING gin (name gin_trgm_ops);

CREATE TABLE model_numbers (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    model_id      uuid NOT NULL REFERENCES models (id),
    model_number  text NOT NULL UNIQUE,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE model_compatibility (
    model_a     uuid NOT NULL REFERENCES models (id),
    model_b     uuid NOT NULL REFERENCES models (id),
    part        part_type NOT NULL,
    confidence  compat_confidence NOT NULL DEFAULT 'UNVERIFIED',
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (model_a, model_b, part),
    CHECK (model_a <> model_b)
);

CREATE TABLE catalog_requests (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    requested_by  uuid REFERENCES users (id) ON DELETE SET NULL,
    brand_text    text NOT NULL,
    model_text    text NOT NULL,
    status        text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'ADDED', 'REJECTED')),
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);

-- Admin ---------------------------------------------------------------------

CREATE TABLE admin_users (
    id                      uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    username                text NOT NULL UNIQUE,
    password_hash           text NOT NULL,
    totp_secret_encrypted   text,
    created_at              timestamptz NOT NULL DEFAULT now(),
    updated_at              timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE audit_log (
    id             bigserial PRIMARY KEY,
    admin_user_id  uuid REFERENCES admin_users (id),
    action         text NOT NULL,
    target_type    text NOT NULL,
    target_id      text,
    reason         text,
    details        jsonb NOT NULL DEFAULT '{}'::jsonb,
    created_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX audit_log_target_idx ON audit_log (target_type, target_id);

-- Platform ------------------------------------------------------------------

CREATE TABLE outbox_events (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type    text NOT NULL,
    payload       jsonb NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    processed_at  timestamptz
);
CREATE INDEX outbox_events_unprocessed_idx ON outbox_events (created_at) WHERE processed_at IS NULL;

CREATE TABLE settings (
    key         text PRIMARY KEY,
    value       jsonb NOT NULL,
    updated_at  timestamptz NOT NULL DEFAULT now()
);
