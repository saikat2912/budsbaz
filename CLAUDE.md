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

- Base package `com.budsbaz`. Each direct sub-package is a module: `auth`, `users`, `geo`, `catalog`, `listings`, `wanted`, `search`, `chat`, `meetups`, `deals`, `trust`, `notifications`, `media`, `admin`, `web`, `compliance`, plus `platform` (shared: `ApiException`, error handling, `Clock`; no tables, no business logic).
- Current dependencies: `auth` → `users`, `compliance`; `users` → `geo`; `admin` → `catalog`; everything may use `platform`. No cycles: when a lower module must tell a higher one something, publish an event (e.g. `users.AccountDeletionRequested` → `auth` revokes tokens).
- A module's public API is the types in its top-level package. Sub-packages (e.g. `auth.otp`) are internal.
- Modules never use another module's repositories, entities or tables. Talk through public services or Spring application events.
- Cross-module async work (matching, alerts) goes through the outbox (`outbox_events`), written in the same transaction as the change.

## Data rules

- Flyway only (`backend/src/main/resources/db/migration`). Never edit a released migration; add a new one.
- Data access uses Spring `JdbcClient` with explicit SQL (PostGIS functions, enum casts like `cast(:t as account_type)`). No JPA entities so far; `ddl-auto: validate` stays on.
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
- Own HS256 JWT access tokens (15 min, `sub` = user id, `did` = device id) + rotating refresh tokens (90 days, SHA-256 hashed, per device). Reusing a rotated refresh token revokes the whole device.
- `budsbaz.auth.jwt-secret` (≥ 32 bytes) must be set; the `local` profile has a dev value, production uses `JWT_SECRET`.
- Controllers get the user with `@AuthenticationPrincipal Jwt jwt` → `UUID.fromString(jwt.getSubject())`.
- Error codes in use: `phone.invalid`, `otp.invalid`, `rate_limited`, `consent.required`, `consent.invalid`, `device.account_limit`, `account.blocked`, `token.invalid|reused|revoked|expired`, `validation.failed`, `request.malformed`, `location.invalid|outside_service_area|unknown_area|required`, `profile.display_name_invalid|language_invalid`, `account_type.downgrade_not_allowed`, `shop.not_a_shop_account|brands_invalid|opening_hours_invalid`.

## Admin panel

- Server-rendered Thymeleaf under `/admin` (templates in `templates/admin/`), its own `@Order(1)` session-based security chain with CSRF. The API chain handles everything else.
- Sign-in is two steps: form login grants `ADMIN_PASSWORD_OK`; a TOTP code (RFC 6238, `admin.Totp`) upgrades the session to `ROLE_ADMIN`. First sign-in enrols an authenticator app. 5 wrong codes end the session.
- TOTP secrets are AES-GCM encrypted (`budsbaz.admin.totp-encryption-key`, prod `ADMIN_TOTP_KEY`). Changing that key locks every admin out.
- No sign-up: the first admin comes from `ADMIN_BOOTSTRAP_USERNAME` / `ADMIN_BOOTSTRAP_PASSWORD` when no admin exists (local profile: `admin` / `local-admin-password`).
- Every admin action calls `AuditLog.record(...)`. Admin pages call other modules only through their public services (e.g. `catalog.CatalogAdmin`).
- Templates call record accessors with parentheses: `${model.name()}`.

## Testing

- JUnit 5; Testcontainers with `postgis/postgis` for anything touching the database.
- Every module change keeps `ModularityTests` green.
