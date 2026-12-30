# Verification

Use a disposable PostgreSQL database with the local variables and run mvn clean verify in backend. Set CONTAINER_TEST=true with Docker to repeat against a fresh PostgreSQL container. In frontend run npm ci, npm run build, npx playwright install chromium and npm test. Review regenerated screenshots for clipping. Require dependency scans and secret checks in CI.
