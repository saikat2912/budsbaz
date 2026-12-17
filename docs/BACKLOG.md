# Backlog

Things noticed while building that belong to a later milestone. Move items into `PROGRESS.md` when their milestone starts.

| Item | Milestone | Note |
| --- | --- | --- |
| `FirebaseOtpProvider` (verify Firebase ID token) | 1 | Needs Firebase project + service account (never commit the JSON) |
| `Msg91OtpProvider` | 7 | Needs business registration + DLT approval |
| Maven wrapper (`mvn wrapper:wrapper`) | 1 | Generate on first local build so CI and laptops use the same Maven |
| Separate admin security chain (form login + TOTP) | 1 | API chain currently denies everything except health |
| Purge job for accounts in `DELETION_REQUESTED` | 5 | 30-day deletion rule |
| Chat message retention job (180 days) | 4 | |
| WhatsApp OTP channel | Post-launch | After Meta business verification |
