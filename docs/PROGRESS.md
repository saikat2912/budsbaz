# Progress

## Current milestone: 1 — Foundation

### Done
- **PR #1 — scaffold:** monorepo, CI, PostGIS compose, module skeleton + boundary test, Flyway V1/V2, `OtpProvider` + dev provider, `DistanceFormatter`
- **PR #2 — sign-in, profiles, areas:** OTP request/verify, JWT + rotating refresh tokens with reuse detection, rate limits, sign-up consent, `/me` profile/location/shop/deletion, public areas API, RFC 7807 errors
- **PR #3 — admin panel + catalog editor:**
  - `/admin` with its own session-based, CSRF-protected security chain
  - Two-step sign-in: password, then authenticator code (RFC 6238); first sign-in enrols the app; lockout after 5 wrong codes
  - First admin from bootstrap settings; TOTP secrets encrypted with AES-GCM
  - Dashboard (catalog counts, recent actions) and full audit log page
  - Catalog editor: families and models per brand, generation/variant, confidence, listable parts, pairing steps in en/hi/kn, model numbers, merge duplicates (publishes `catalog.ModelsMerged`)
  - Every admin action is audit-logged

### Next (Milestone 1 remaining)
1. Catalog read endpoints for the app (brands, models by brand, model detail with pairing steps, look-up by model number), with caching
2. Flutter project + onboarding screens S-01 to S-06 against the API
3. `FirebaseOtpProvider`

### Open questions
- Confirm build hours (14 h/week incl. weekends, or ~10 h/week weekdays only)
- Verify area centre points and the 35 km service radius on a map
- Enter verified launch models through the catalog editor (never from memory)
- Bump Spring Boot to the latest stable release on first local build
