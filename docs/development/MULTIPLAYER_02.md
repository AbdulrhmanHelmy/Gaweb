# Phase 2 · Multiplayer checkpoint

The multiplayer recovery checkpoint is complete. Phase 2 remains open for separate acceptance work.

## Rated admission

POST /api/games persists the requesting player and the server's frozen deck in a waiting game. The same UUID resumes the search. A second eligible account receives that UUID, both memberships become ready and the server starts a three-second countdown. A queued host may cancel or leave. Queue expiry is three minutes. Active ranked games expire after one hour.

Entry rating is 1000 plus accumulated rating deltas. The oldest compatible waiting host accepts a difference of 100 at entry, expanding by 100 per completed 30 seconds up to 500. New arrivals attempt immediate matching. Every five seconds the JVM considers up to 24 compatible proposals, ordered by queue time and UUID. When two existing tickets pair, the displaced host recovers the live UUID through its authenticated ticket. The client stores the new UUID. Admission uses a PostgreSQL transaction advisory lock and game-row locks. Verification, suspension, minor consent and blocks apply to both sides. The room trigger records one result per player and applies ±16 for a decisive match or zero for a draw.

A null scope means general knowledge. The optional positive scopeId on the admin competition form attaches a separately reviewed question to a visible curriculum node. Ranked sourceId accepts the stable grade, subject, unit or subtree identifier. Both tickets must select the same root. The server selects ten isolated questions at 20 seconds each. A shortage returns HTTP 422 with available and requested counts. The server rechecks prompt, options and answers before pairing. Authors cannot nominate an ordinary bank directly. No migration inserts competition questions.

## Admission and deadlines

Friendly, team, royale, room, tournament and asynchronous invitations use 12 uppercase hexadecimal digits (48 random bits). An advisory lock serializes allocation with at most eight attempts. The account limit is 30 code attempts a minute within this JVM. UUID admission remains available to existing links. A guest can leave before countdown. A host leaving the lobby cancels it. Reopening a room uses its stored membership. A disconnected player keeps their seat and the clock runs.

An adult owner may select a private bank in a friendly duel. Only owned questions are frozen. One eligible adult guest may play. Spectators and guest-created rematches are denied. The guest gains no bank permission. Other multiplayer modes keep the reviewed public selection policy. Player numbers and bracket positions are room-local. Unsettled rated rivals have their scores masked.

The round worker runs every three seconds, taking up to 48 due player turns and 16 tournament rooms under game locks. It also checks up to 32 expired asynchronous attempts. The 15-second cleanup worker covers abandoned synchronous matches and bounded expiry deletion. Countdown uses a database timestamp. GET can calculate remaining time without making a participant submit a move. Existing solo timeout processing still runs in the state handler.

## Query and operational limits

V22 indexes waiting tickets, competitive scope and starts. Setup counts use SQL aggregation. Ordinary setup returns at most 30 IDs to Java. Random top-N still evaluates eligible rows, so PostgreSQL work grows with the pool. Frozen decks survive content edits. The adventure route is sorted within the sampled candidates only, so routes over 30 eligible items can change on a new creation. Matchmaking serializes admissions with an advisory lock. The scheduler filters compatibility before the batch limit and locks both game records before enrollment. It skips overlaps and retries on the next pass. The candidate scan grows with the number of active tickets. One adult-owned friendly deck is the supported private sharing case. The curriculum control accepts a numeric ID. No production content was provisioned.

## Local acceptance

- Maven clean verify against disposable loopback PostgreSQL 18.7 validated 22 migrations. 68 tests discovered, 67 passed, one conditional container test skipped. All 27 Arena tests passed.
- npm ci, TypeScript no-emit, production build, Chromium installation and Playwright completed. The first browser run had three timeouts. The full rerun passed 12/12 in 41.9 seconds.
- Two new accounts registered, verified through a local mail sink, recovered credentials and authenticated. Ten concurrent friendly rooms with this same pair completed in 7,699 ms including countdown. Socket reconnect, frozen questions and the two scores were asserted.
- On a fresh local database the two clients submitted ranked requests concurrently, received one game, answered ten matching prompts and settled 1,000–0. Ratings read back as 1,016 and 984. Direct SQL confirmed two result rows with deltas +16 and −16. The disposable fixture supplied exactly ten prompts. The CI workflow seeds its ephemeral service only.
- Guardian-policy changes and accessibility coverage remain separate acceptance work.

## Multiplayer recovery acceptance · follow-up to 4e20719

### Invitation collisions

The integration test injected the same occupied 48-bit value seven times, then a free value. Attempt eight succeeded. The original code still admitted its guest to the original room. Eight occupied values produced a conflict with no assignment. The production generator remains SecureRandom, with the existing database uniqueness constraint and transaction advisory lock.

### Queue fairness

The previous batch limit let 24 unmatched hosts consume every widening pass. The scheduler now considers verified, eligible hosts with still-reviewed decks, orders compatible proposals by age and UUID, and skips previously used tickets. Immediate admission uses the same tie-breaker. Compatible players behind a permanently unmatched prefix can progress.

The transactional regression exercised 76 tickets with 26 older incompatible players and five waves of five pairs. A separate wall-clock run inserted 76 synthetic accounts and tickets directly into a disposable PostgreSQL database. The live Spring scheduler received five waves ten seconds apart. Twenty-six isolated tickets stayed queued. All 25 compatible pairs started once, with 50 distinct ready members. The 200-point gaps became eligible after 30 seconds. The measured host waits were 33.242–39.428 seconds excluding the three-second countdown. The socket journey ran concurrently against that service. These timings measure the widening worker with seeded tickets. They do not establish peak HTTP throughput or a production latency guarantee.

### Two-client recovery

The first run exposed a Royale race. A player finishing the last question could eliminate the returning opponent before that opponent submitted. Settlement now checks the survivor's turn after the move. A separate integration test verifies both submissions and exactly two results. A mixed-owner private-bank fixture also exposed a random selection failure. Counts and sampling now apply ownership before the SQL limit.

| Room | Recovery and settlement evidence |
|---|---|
| Friendly, Team, Royale, Room, Tournament, Async | Both clients reconnected in each mode. Each room finished 100–0 and rejected the repeated move with HTTP 409. |
| Ranked | Both clients reconnected after automatic pairing. Ten prompts stayed synchronized with no live answer key or correctness flags. A duplicate final move returned HTTP 409. The result was 1,000–0 and ratings were 1,016 and 984. |

The journey destroyed both browser pages and their sockets, retained authenticated sessions, then opened new pages and sockets. It checked admission, both memberships, question, options, turn, non-increasing time and refresh delivery after play. It exercises a live active-round transport reset with two participants per mode. Browser restarts with expired credentials, every bracket size and failover between servers are outside this measurement. The separate friendly concurrency run finished ten rooms in 9,343 ms with the same two accounts.

### Verification

Local clean Maven verify on a fresh disposable PostgreSQL database discovered 71 tests. 70 passed with one conditional container check skipped. Arena passed 30/30. npm ci, no-emit TypeScript, production build and Chromium installation completed. All 12 Playwright checks passed in 39.0 seconds. The CI live journey now requires all seven reconnect paths. See [reproduction instructions](TESTING_STRATEGY.md).

## Phase 2 · Milestone B

Tournament capacity requires four questions per possible knockout stage. Limits of 2, 3–4, 5–8, 9–16 and 17–32 require 4, 8, 12, 16 and 20 questions respectively. Creation validates the declared limit. An explicit deck without a limit caps admission at the supported size. Start validates the frozen deck against actual membership. The initial shuffle assigns opponents and the first bye. A returning bye holder moves away from the bye slot if another bye is necessary.

Each pair compares correct answers after three shared questions. A timeout contributes zero. Only tied pairs play the fourth question. A resolved pair keeps its persisted winner while other pairs play. A bye advances without submitting. An exhausted tie records a draw for that pair and advances neither player. The remaining winners continue. One remaining winner takes the championship. If no winner remains the tournament ends in a draw, including a tied final. No random tie resolution is used. Losers share the position immediately after the stage's qualifying slots. Finalists who draw share first place. V25 records pairings, placement and outcomes and copies each player's settlement to the results row when they finish.

Royale settles each question once all active players have answered or timed out. Correct players stay in, incorrect players and absentees share an elimination round, and a sole survivor wins. If everyone misses, that round's participants draw. Multiple survivors at deck exhaustion share first place and draw. Previously eliminated participants keep their outcomes. Only missing turns consume the 48-row worker allowance. The generic cleanup worker defers Royale to this worker.

### Local acceptance evidence

- Fresh disposable PostgreSQL applied V1 through V25. A second database reached V22, then applied V23 through V25. Running the current scheduler against the intentionally paused V22 schema produced missing-column errors before upgrade. The upgraded application started successfully.
- The ranked regression used a verified outsider and a curriculum node with ten competition rows. Changing ownership and visibility reduced the available count from ten to zero and prevented game creation.
- Arena exercised 2, 3, 4, 8 and 16 entrants, byes, a drawn final and a drawn pairing alongside decided matches. A four-player Royale test checked two remaining correct answers, two timeouts and repeated worker runs.
- TypeScript and production build passed. Chromium passed 12/12 in 35.2 seconds. Existing listeners required isolated ports. The live run used a temporary frontend copy with those ports and a local mail sink.
- Ten friendly rooms completed in 6,829 ms including countdown. Three verified Royale accounts submitted concurrently. One disconnected before turn two. Without client polling the worker settled a 200-point winner and two 100-point eliminations in round two. Reconnect, replay rejection and score checks passed for Friendly, Team, Royale, Room, Tournament, Async and Ranked. The tournament settled 300–0 with places one and two. Ranked settled 1,000–0 and returned ratings 1,016 and 984. SQL found zero mismatches in scores, outcomes or placements across all seven tournament and Royale results.
- The first live run preceded the cleanup-worker exclusion. The regression invokes cleanup before processing overdue Royale moves. Docker was unavailable for the conditional container test.
