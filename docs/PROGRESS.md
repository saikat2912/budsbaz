# Progress

## Current milestone: 1 — Foundation

### Done
- **PR #1 — scaffold:** monorepo, CI, PostGIS compose, module skeleton + boundary test, Flyway V1/V2, `OtpProvider` + dev provider, `DistanceFormatter`
- **PR #2 — sign-in, profiles, areas:**
  - `POST /api/v1/auth/otp/request`, `/otp/verify`, `/token/refresh`, `/logout`
  - JWT access tokens + rotating refresh tokens with reuse detection; device records
  - Limits: 5 OTP requests/number/hour, 10/device/hour, 10 verifications/number/hour, 3 accounts/device
  - Sign-up requires TERMS + PRIVACY consent, stored with version and language
  - `GET/PATCH/DELETE /api/v1/me`, `PUT /api/v1/me/location` (GPS or area), `PUT /api/v1/me/shop`
  - `GET /api/v1/areas`, `GET /api/v1/areas/resolve` (public)
  - RFC 7807 errors with stable `code`; `platform` module
  - Account deletion request revokes all sessions (event from `users` to `auth`)

### Next (Milestone 1 remaining)
1. Admin panel: separate security chain, login with TOTP, audit log writes
2. Admin catalog editor (brands → families → models, confidence, pairing steps per language, merge)
3. Catalog read endpoints for the app, with caching
4. Flutter project + onboarding screens S-01 to S-06 against these endpoints
5. `FirebaseOtpProvider`

### Open questions
- Confirm build hours (14 h/week incl. weekends, or ~10 h/week weekdays only)
- Verify area centre points and the 35 km service radius on a map
- Bump Spring Boot to the latest stable release on first local build
