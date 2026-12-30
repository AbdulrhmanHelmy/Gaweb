# Foundation verification

Acceptance requires a single migrated JVM, healthy probes, bilingual responsive preview, reproducible builds, clean scans and green CI. See ROADMAP.md for subsequent gates.

Windows results: Maven clean verify passed against local PostgreSQL after fixing schema selection. One integration test passed and the Docker-specific duplicate was skipped. Flyway applied V1 and both probes returned UP. Next production build passed. Chromium passed both widths in both directions after correcting mobile overflow. npm audit reported zero vulnerabilities. See operations/MEMORY_BUDGET.md for startup measurements.

Docker Desktop failed to start. Image execution and Testcontainers require a Docker host. Check the Foundation workflow for hosted checks. No business endpoints exist yet, so DTO validation and OpenAPI operation coverage begin with the first business route.
