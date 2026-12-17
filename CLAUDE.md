# CLAUDE.md — budsbaz engineering guide

Read `docs/PRD.md` (full spec, exported from the Claude doc) or `docs/PRD-SUMMARY.md` before changing behaviour. Check `docs/PROGRESS.md` for the current milestone.

## Working rules

- Plan first; build in slices that fit a 2-hour session; run tests after each slice.
- Stay inside the current milestone. Anything else goes in `docs/BACKLOG.md`.
- Never invent product data (model numbers, prices, compatibility). Use `TODO-VERIFY`.
- Update `docs/PROGRESS.md` at the end of every slice.

## Commands

```bash
docker compose up -d               # local Postgres + PostGIS
cd backend && mvn verify           # all backend tests
cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=local  # run API on :8080 with dev OTP
```

## Architecture rules (enforced by `ModularityTests`)

- Base package `com.budsbaz`. Each direct sub-package is a module: `auth`, `users`, `geo`, `catalog`, `listings`, `wanted`, `search`, `chat`, `meetups`, `deals`, `trust`, `notifications`, `media`, `admin`, `web`, `compliance`.
- A module's public API is the types in its top-level package. Sub-packages (e.g. `auth.otp`) are internal.
- Modules never use another module's repositories, entities or tables. Talk through public services or Spring application events.
- Cross-module async work (matching, alerts) goes through the outbox (`outbox_events`), written in the same transaction as the change.

## Data rules

- Flyway only (`backend/src/main/resources/db/migration`). Never edit a released migration; add a new one.
- UUID primary keys, `created_at` / `updated_at` on every table.
- Postgres enums for part type, account type and compatibility confidence (map with `@JdbcTypeCode(SqlTypes.NAMED_ENUM)`).
- Locations are `geography(Point,4326)`. Exact coordinates never leave the server: public responses carry area name, distance rounded to 0.5 km (`geo.DistanceFormatter`) and estimated minutes.
- Phone numbers never appear in public responses or logs.

## API rules

- REST JSON under `/api/v1`; errors as RFC 7807 `ProblemDetail` with a stable `code` property the app can translate.
- Cursor pagination; idempotency keys on create endpoints; `X-App-Version` header checked against a minimum version.

## Auth

- `auth.otp.OtpProvider` implementations are selected by `budsbaz.auth.otp-provider` through `OtpProviderRegistry`.
- `dev` (local only, fixed code), `firebase` (development builds), `msg91` (launch). Firebase and MSG91 are not implemented yet.
- Own JWT access tokens (15 min) + rotating refresh tokens (90 days, hashed, per device) — Milestone 1 work.

## Testing

- JUnit 5; Testcontainers with `postgis/postgis` for anything touching the database.
- Every module change keeps `ModularityTests` green.
