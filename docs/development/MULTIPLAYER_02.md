# Phase 2 · Multiplayer checkpoint

This checkpoint covers matchmaking, rooms and settlement. Phase 2 remains open.

## Rated admission

POST /api/games persists the requesting player and the server's frozen deck in a waiting game. The same UUID resumes the search. A second eligible account receives that UUID, both memberships become ready and the server starts a three-second countdown. A queued host may cancel or leave. Queue expiry is three minutes. Active ranked games expire after one hour.

Entry rating is 1000 plus accumulated rating deltas. The oldest compatible waiting host accepts a difference of 100 at entry, expanding by 100 per completed 30 seconds up to 500. New arrivals attempt immediate matching. Every five seconds the same JVM revisits up to 24 older tickets. When two existing tickets pair, the displaced host recovers the live UUID through its authenticated ticket. The client stores the new UUID. Admission uses a PostgreSQL transaction advisory lock and game-row locks. Verification, suspension, minor consent and blocks apply to both sides. The room trigger records one result per player and applies ±16 for a decisive match or zero for a draw.

A null scope means general knowledge. The optional positive scopeId on the admin competition form attaches a separately reviewed question to a visible curriculum node. Ranked sourceId accepts the stable grade, subject, unit or subtree identifier. Both tickets must select the same root. The server selects ten isolated questions at 20 seconds each. A shortage returns HTTP 422 with available and requested counts. The server rechecks prompt, options and answers before pairing. Authors cannot nominate an ordinary bank directly. No migration inserts competition questions.

## Admission and deadlines

Friendly, team, royale, room, tournament and asynchronous invitations use 12 uppercase hexadecimal digits (48 random bits). An advisory lock serializes allocation with at most eight attempts. The account limit is 30 code attempts a minute within this JVM. UUID admission remains available to existing links. A guest can leave before countdown. A host leaving the lobby cancels it. Reopening a room uses its stored membership. A disconnected player keeps their seat and the clock runs.

An adult owner may select a private bank in a friendly duel. Only owned questions are frozen. One eligible adult guest may play. Spectators and guest-created rematches are denied. The guest gains no bank permission. Other multiplayer modes keep the reviewed public selection policy. Player numbers and bracket positions are room-local. Unsettled rated rivals have their scores masked.

The round worker runs every three seconds, taking up to 48 due player turns and 16 tournament rooms under game locks. It also checks up to 32 expired asynchronous attempts. The 15-second cleanup worker covers abandoned synchronous matches and bounded expiry deletion. Countdown uses a database timestamp. GET can calculate remaining time without making a participant submit a move. Existing solo timeout processing still runs in the state handler.

## Query and operational limits

V22 indexes waiting tickets, competitive scope and starts. Setup counts use SQL aggregation. Ordinary setup returns at most 30 IDs to Java. Random top-N still evaluates eligible rows, so PostgreSQL work grows with the pool. Frozen decks survive content edits. The adventure route is sorted within the sampled candidates only, so routes over 30 eligible items can change on a new creation. Matchmaking uses one advisory lock and revisits the oldest 24 tickets per pass. Busy queues can delay later expansions. One adult-owned friendly deck is the supported private sharing case. The curriculum control accepts a numeric ID. No production content was provisioned.

## Local acceptance

- Maven clean verify against disposable loopback PostgreSQL 18.7 validated 22 migrations. 68 tests discovered, 67 passed, one conditional container test skipped. All 27 Arena tests passed.
- npm ci, TypeScript no-emit, production build, Chromium installation and Playwright completed. The first browser run had three timeouts. The full rerun passed 12/12 in 41.9 seconds.
- Two new accounts registered, verified through a local mail sink, recovered credentials and authenticated. Ten concurrent friendly rooms with this same pair completed in 7,699 ms including countdown. Socket reconnect, frozen questions and the two scores were asserted.
- On a fresh local database the two clients submitted ranked requests concurrently, received one game, answered ten matching prompts and settled 1,000–0. Ratings read back as 1,016 and 984. Direct SQL confirmed two result rows with deltas +16 and −16. The disposable fixture supplied exactly ten prompts. The CI workflow seeds its ephemeral service only.
- Collision retries, queue fairness at sustained load, every guardian-policy transition, and complete mode-by-mode disconnect and accessibility coverage remain unmeasured. The friendly load test shares two accounts. Ten distinct ranked pairs were not load-tested.
