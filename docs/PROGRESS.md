# Progress

## Current milestone: 1 — Foundation

### Done
- Monorepo layout, `CLAUDE.md`, README, CI (backend build + Flutter job that activates once `app/` exists)
- `docker-compose.yml` with PostgreSQL 16 + PostGIS
- Spring Boot skeleton with 16 module packages; Spring Modulith boundary test
- Flyway V1: accounts, devices, refresh tokens, shops, consent records, areas, catalog tables, admin users, audit log, outbox, settings
- Flyway V2: Bengaluru areas (coordinates `TODO-VERIFY`), 8 launch brands, default settings
- `auth.otp`: `OtpProvider` interface, `OtpProviderRegistry`, `DevOtpProvider` (local profile only)
- `geo.DistanceFormatter`: public distance rounding + travel-time estimate
- Tests: modularity, Testcontainers smoke test, distance formatting, OTP providers

### Next (Milestone 1 remaining)
1. Generate the Flutter project (`app/README.md`) and onboarding screens S-01 to S-06
2. Auth endpoints: request OTP, verify OTP, issue JWT + refresh token, refresh, logout; Bucket4j OTP limits
3. RFC 7807 error handler with stable `code` property
4. Users: profile + shop profile endpoints
5. Geo: GPS → area, list areas
6. Catalog read endpoints with caching
7. Admin: login with TOTP, catalog editor, audit log writes
8. Compliance: consent records on sign-up, account deletion request

### Open questions
- Confirm build hours (14 h/week incl. weekends, or ~10 h/week weekdays only)
- Verify area centre points on a map
- Bump Spring Boot to the latest stable release on first local build
