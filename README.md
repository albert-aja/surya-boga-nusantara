# Surya Boga Nusantara — Food Factory Management System

Factory-only system (TWMS + PMS + process control) for **factory-processed foods**: buying and receiving, formulation, processing, packaging (bought or crafted in-house), packing (retail and bulk), cold-chain warehouse, lot traceability, and factory operational cost.

Out of scope: retail, e-commerce, dispatch/shipments, selling price and P&L, kitchen/commissary food. The old SMS store link and the dispatch module were removed on 2026-12-17.

Design and plans: `docs/superpowers/specs/2026-12-17-food-factory-pivot-design.md`, `docs/superpowers/plans/`. Source rules: `docs/domain/`. Older `docs/architecture/` files describe the furniture-era system and are kept as history.

```
fms-backend/   Spring Boot modular monolith (Java 21, Postgres, Flyway; package still com.pms)
fms-web/       Factory web app (React)
fms-mobile/    Factory mobile app (Flutter, offline queue)
docker-compose.yml   Postgres + backend + web
```

Run: `docker compose up -d --build` (set values in `.env`, copied from `.env.example`), or only the database with `docker compose up -d pms-postgres` and run the apps from their folders.

Backend tests without Docker: `./mvnw -q test "-Dtest=!*IT"` in `fms-backend`. `*IT` tests need Docker (Testcontainers).
