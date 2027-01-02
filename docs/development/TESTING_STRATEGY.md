# Verification

Use a disposable PostgreSQL database with the local variables and run mvn clean verify in backend. Set CONTAINER_TEST=true with Docker to repeat against a fresh PostgreSQL container. In frontend run npm ci, npm run build, npx playwright install chromium and npm test. Review regenerated screenshots for clipping. Require dependency scans and secret checks in CI.

## Live room journey

Run only on a disposable database. Use a local backend with SPRING_MAIL_HOST=127.0.0.1 and SPRING_MAIL_PORT=25299. Leave that port free for the test inbox. Set GAWEB_ORIGIN=http://localhost:3000 and API_ORIGIN to the reachable backend origin at frontend build time. Start both services. From frontend run node tests/live-room.cjs. It creates and verifies two random accounts, joins the second player to a friendly match, checks socket delivery, answers concurrently and verifies both scores. The test uses a local mail sink. A real relay should never receive these test addresses. Use an isolated database for repeated runs because account rate limits persist. Run npm test separately with port 3000 free.
Set GAWEB_TEST_ROOMS=10 before invoking the journey for ten simultaneous matches sharing the same pair of accounts. Each match checks the connection and both final scores.

For the rated extension, use a freshly migrated disposable database. Run the ten-row fixture from the CI live-room step against that isolated service only. Set GAWEB_TEST_RANKED=1 and GAWEB_TEST_ROOMS=10 before running the journey. Both concurrent queue calls must return one room. Check ten synchronized prompts, no correctness disclosure, final scores of 1000 and 0 and rating changes of +16 and -16.

## Phase 2 room recovery and scheduled widening

Use the live journey above with GAWEB_TEST_RECOVERY=1, GAWEB_TEST_RANKED=1 and GAWEB_TEST_ROOMS=10 together. Run on a separate database from Maven since the live fixture adds competition rows. Both browser contexts must reconnect with their original authenticated membership in each mode. Replayed moves must be rejected.

For the wall-clock queue check, start the backend on a freshly migrated disposable database named gaweb_recovery. Seed just the ten ephemeral prompts from the CI step. Run psql -X -v ON_ERROR_STOP=1 -d gaweb_recovery -f frontend/tests/queue-load.sql from the repository root with the disposable host, port and local account selected. The script creates 76 synthetic accounts and inserts snapshots directly for deterministic ratings. Keep the scheduler running through five waves and the verification block. It fails if an incompatible ticket pairs or expires, an expected pairing misses the timing window, or a member is duplicated. Discard the database after the run.
