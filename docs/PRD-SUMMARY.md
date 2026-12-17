# PRD summary — [AppName]

The full PRD (26 sections, user stories, acceptance criteria, screens, architecture) lives in the Claude doc. Export it to Markdown and save it as `docs/PRD.md`; this page is the one-screen version.

## What we're building

A Bengaluru-only, Android-first marketplace for second-hand earbuds and, above all, **single parts**: one left bud, one right bud, or a charging case. A structured catalog (brand → family → model → generation → variant) with **compatibility confidence** (Verified / Likely / Unverified / Not cross-compatible) matches parts across owners. Public launch target: mid-September 2027.

## Locked decisions

| Area | Decision |
| --- | --- |
| Payments | Cash/UPI at the meetup; no on-platform payments in MVP |
| Logistics | In person; shipping later, only with escrow |
| Supply | Individuals + repair shops/dealers; shops verified by documents |
| Geography | Bengaluru; Koramangala–HSR–BTM for demand, SP Road shops for supply |
| Languages | English default; full Hindi and Kannada |
| Revenue | Individuals free forever; shops pay after 3 free months; ad slots built but off |
| Catalog launch brands | Apple, Samsung, OnePlus, Nothing, Sony, JBL, boAt, Noise |
| Limits | New accounts 3 listings (7 days); individuals 20; verified shops 200 |
| Wanted requests | Max 5 per individual; each alerts at most 3 nearby verified shops |
| Chat | In-app; phone numbers allowed with a warning; kept 180 days |
| Deals | Seller marks sold, buyer confirms; 72 h without buyer = no trust credit |
| Privacy | Area name + distance rounded to 0.5 km publicly; no exact coordinates |
| Stack | Spring Boot modular monolith, PostgreSQL + PostGIS, Flutter, Thymeleaf admin, own WebSocket chat |
| OTP | Firebase during development; MSG91 at launch |
| Budget | ~₹3,000/month running cost |

## Core loop

Search or create a wanted request → get matched (push alert) → chat → plan a meetup at a safe spot → **pairing test before paying** → both confirm the deal.

## Milestones (target dates, 2027)

| # | Milestone | Dates |
| --- | --- | --- |
| 1 | Foundation: auth, users, areas, catalog + admin catalog editor | Jan 4 – Feb 7 |
| 2 | Supply: listings, photos, shops, batch mode | Feb 8 – Mar 14 |
| 3 | Demand: search, wanted requests, matching, push | Mar 15 – Apr 18 |
| 4 | Chat, meetups, pairing checklist, deals | Apr 19 – May 30 |
| 5 | Safety and admin: reports, auto-flags, queue, grievances, deletion | May 31 – Jun 27 |
| 6 | Web pages, languages, ad slots | Jun 28 – Jul 18 |
| 7 | Hardening, MSG91 switch | Jul 19 – Aug 8 |
| — | Closed beta → public launch | Aug 9 – Sep 13 |
