# Backlog

Things noticed while building that belong to a later milestone. Move items into `PROGRESS.md` when their milestone starts.

| Item | Milestone | Note |
| --- | --- | --- |
| `FirebaseOtpProvider` (verify Firebase ID token) | 1 | Needs Firebase project + service account (never commit the JSON) |
| `Msg91OtpProvider` | 7 | Needs business registration + DLT approval |
| Maven wrapper (`mvn wrapper:wrapper`) | 1 | Generate on first local build so CI and laptops use the same Maven |
| Purge job for accounts in `DELETION_REQUESTED` | 5 | 30-day deletion rule; also hide their listings once listings exist |
| Chat message retention job (180 days) | 4 | |
| WhatsApp OTP channel | Post-launch | After Meta business verification |
| `X-App-Version` minimum-version check (HTTP 426) | 6 | Read `app.min_version` from `settings` |
| Rate limiter cleanup of idle keys; move to Redis with 2+ servers | Scale | In-memory map grows with distinct phones/devices |
| Prune expired/revoked refresh tokens | 5 | Nightly job |
| Replace 35 km service radius with a real Bengaluru boundary polygon | Pre-launch | `geo.Areas` |
| Distance from a manually picked area should use the area centre | 3 | `users.location` is null when an area is picked from the list |
