# budsbaz

Working title: **[AppName]**. A hyperlocal marketplace in Bengaluru for buying, selling and swapping second-hand earbuds, especially single lost parts (one left bud, one right bud, or a charging case).

## Repository layout

| Path | What it holds |
| --- | --- |
| `backend/` | Spring Boot modular monolith (Java 21, Maven), PostgreSQL + PostGIS, Flyway |
| `app/` | Flutter Android app (to be generated with `flutter create`, see `app/README.md`) |
| `docs/` | Product spec summary, progress, backlog, translation review list |
| `docker-compose.yml` | Local PostgreSQL 16 with PostGIS |
| `.github/workflows/ci.yml` | Build and test on every push and pull request |

## Run locally

```bash
docker compose up -d          # PostgreSQL + PostGIS on localhost:5432
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=local   # http://localhost:8080/actuator/health
mvn verify                    # unit tests, module-boundary test, Testcontainers smoke test
```

Requirements: JDK 21, Maven 3.9+, Docker.

## Where to start reading

1. `docs/PRD-SUMMARY.md` — product decisions in one page (full PRD lives in the Claude doc; export it to `docs/PRD.md`).
2. `CLAUDE.md` — engineering conventions and architecture rules.
3. `docs/PROGRESS.md` — what's done and what's next.
