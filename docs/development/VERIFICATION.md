# Gaweb integration and acceptance record

**Release decision — hold for further work.** All five phases have implementation commits. Product acceptance and operational sign-off remain open. This report covers the Spring monolith, Next frontend and shared PostgreSQL database on the main branch. The roadmap and feature catalog remain binding.

## Release candidate stabilization

**Hold production sign-off.** The following results supersede the earlier local evidence. Commits in order: 8eb45ff accounts, 95e23f7 provider, d5f12d7 rooms, c67f48a family and rewards, 490b040 CI and mail, e712c0a selected-bank review, 6a18ebe Compose readiness retries.

- Java 21, Maven clean verify in 61 s against a fresh PostgreSQL 19 database. 35 passed, 0 failed, 1 Docker repeat skipped. All 16 migrations applied. Flyway reports verified support through 18. Hosted verification also used PostgreSQL 17. Native readiness returned UP.
- npm ci, audit (0 vulnerabilities), TypeScript, production build, Chromium install and 6/6 Playwright tests passed. Navigation used an offline API and logged connection errors. Three new routed tests simulate spectator, ranked reload and family permissions. No clipping seen on Arabic 390/1440 and English 390 landing captures. No independent device, assistive technology or complete admin browser pass.
- A local SMTP sink verified two new registrations, password recovery, rejected token reuse (400), replacement login and logout. Ten simultaneous friendly matches with those two accounts took 6,808 ms including countdown. Reopened sockets restored the same prompt, choices, players and turn with non-increasing time. Each result was 0–100. This is a short burst. An additional three-account check through the frontend proxy paired ranked players, rejected ranked watching (409) and unrelated reads (403), accepted two of three concurrent submissions and rejected replay (409). Friendly spectators saw no question, could not answer (403), and saw completion. Rematch produced a distinct identifier and cancellation returned 404 on refresh.
- Windows working set / private memory in MiB at idle, highest sampled during play, and 17 seconds after play were 234.9/274.2, 282.3/321.0 and 259.8/298.8. One Java process, -Xmx256m, 500 ms sampling. Forcing expiry in the disposable source removed all ten games and 20 player rows while preserving 20 results. The later process sample was 248.1/299.9 MiB. Four idle database connections and no active application query at follow-up. The AI queue has eight slots and one worker. The socket cap is 500 with 15-second cleanup. A 512 MiB deployment looks plausible for this burst. Hosted Compose at readiness reported backend 265.4, web 41.76 and database 37.69 MiB on a 15.61 GiB runner. Sustained gameplay inside a 512 MiB cgroup, queue saturation, image decoding and long-term leaks still require measurement.
- PostgreSQL 19 pg_dump -Fc and pg_restore --single-transaction into a new disposable database matched all 16 migration checksums, 2 accounts, 20 moves, 20 results and 1,000 points. Hosted CI also restored on PostgreSQL 17. Use a private archive location outside Git and restore to an empty database before switching traffic.
- Provider tests simulated 429 recovery, 503 exhaustion, timeout, malformed data, structured success, DOCX extraction and redaction. A targeted eight-test AI run also passed with a stubbed provider through the real PostgreSQL worker, token accounting, owner-only review and private bank save. A production frontend rebuild and a separate Playwright check for selecting an owned bank passed with mocked APIs. No live AI configuration was available. Set GAWEB_AI_KEY, GAWEB_AI_URL and GAWEB_AI_MODEL and verify sanitized text and file jobs through draft approval with token accounting. PDF bytes go to the provider as supplied.
- The configured relay negotiated verified TLS 1.3 and accepted authentication. External delivery and link redemption still require an approved recipient. Supply SPRING_MAIL_HOST, SPRING_MAIL_PORT, SPRING_MAIL_USERNAME, SPRING_MAIL_PASSWORD, GAWEB_FROM and GAWEB_ORIGIN. Local unauthenticated mail capture requires disabling SMTP auth and STARTTLS only for the loopback sink. DB_URL, DB_USER, DB_PASSWORD and build-time API_ORIGIN are required for native integration. Keep .env private.
- [Actions run 52963275154](https://github.com/AbdulrhmanHelmy/Gaweb/actions/runs/52963275154) succeeded on e9ae13c. All 37 tests passed including Testcontainers. The frontend gate passed all seven browser cases. Gitleaks and Trivy passed. Both production images built. Compose reached database readiness, API readiness UP, frontend CSRF and /play. The separate native CI duel took 4,753 ms and the PostgreSQL 17 archive comparison passed. The prior run failed on curl 56 immediately after container startup. Bounded readiness retries resolved it. Docker was unavailable on the workstation.
- Back up before V15 and V16. V15 removes minor social memberships and private sharing grants, and V16 cancels legacy ranked rooms and clears the shared pool. Admins must enter confidential questions separately. Ranked decks can fill with private arithmetic. Prompt reservation covers normalized literal titles, with paraphrase detection, large-scale rotation and collusion testing still open.

## Completion matrix

“Exercised” means the named path ran locally. “Partial” means additional behavior or acceptance work remains. A test for one path gives no assurance about every other flow in its row.

| Phase and scope | Shipped behavior | Evidence and remaining work |
|---|---|---|
| 1 · Identity | Register, verify, log in/out, reset, delete, avatars, profile visibility, consent, role and session checks | Local SMTP capture, verification and login exercised. Verified guardian binding, replay and suspension tested. External delivery, full child browser journeys and retention review remain. |
| 1 · Education | Versioned Egyptian stages, school years, grades, terms, subject and topic trees, general topics, language metadata | Demonstration hierarchy and practice questions only. Verify curriculum coverage with educators. |
| 1 · Creator studio | Banks, folders, quizzes, choice, boolean and multiple answers, hint, explanation, tags, difficulty, image URL and formula fields, version history, publication and sharing, grants, search, bulk operations, JSON and reuse | Ownership, history and import tested. Include referenced questions in the same import. KaTeX and HTTPS media now render in study and game views. Check creator examples on devices. No guarantee of full localization for creator text. |
| 2 · AI | HTTPS provider adapter, text, topics, PDF, DOCX, TXT, PNG and JPEG, configurable prompts, bounded jobs, validation, duplicate detection, quota, token counts, cancellation and review into drafts | Malformed output, image processing and redaction tested. Provider response uses JSON mode with explicit Java shape checks. Formal schema interoperability, provider-side cancellation, granular progress and live generation remain open. PDF attachments go to the provider as supplied. |
| 2 · Learning | Per-topic accuracy, history, mistakes, practice, due reviews, generation of explanations and cards, source-based help | Practice tests passed. Review scheduling uses simple intervals. Evaluate instructional quality, mastery and provider behavior with real examples. |
| 3 · Solo | Classic, simulated opponent with difficulty, speed, survival, daily pool, adventure checkpoints, study cards and exam | Classic exercised in browser. Adventure and bot tests included. Daily content and rules need broader testing, unique daily reward policy and a larger reviewed pool. |
| 3 · Social play | Ranked pairing, friendly duels, teams, elimination, invitation rooms, tournament rounds, async clocks, invitations, ready checks, timers, results, replay and room refresh | Live duel and knockout tests passed. Adult score-only spectators, room reload and reconnect exercised. Multi-device and prolonged outage testing remain. Ranked pairing uses an available waiting player. |
| 3 · Integrity | Frozen decks, server timing, member checks, turn uniqueness, transactional scoring, separate competition snapshots, post-commit socket notifications and HTTP refresh | Four concurrent identical attempts settled once. Room responses conceal ranked answer keys. Private imports, fixed decks, practice isolation and abandoned duel settlement tested. A temporary local admin inserted a fresh private question. A regular user received 403 on the admin API, 409 on both manual creation and import of its title, and no hit in search or practice. A distinct private control saved successfully, another account received 404, and a classic game finished. Review pool reuse before launch. |
| 4 · Ranking | XP, levels, rating, optional country and grade, filtered public boards, subject and season filters, awards, activity days, virtual coins, avatars and match records | Settlement and ranking tests passed. Rating changes for completed ranked pairs only. Rating leagues, season totals, friends filters and local-date streaks implemented. Farming resistance and skill matching remain partial. |
| 4 · Community | Published discovery, social controls, safe reactions, saves, connections, blocking, reports, invitations, private groups and moderation | Reactions and blocking exercised. Creator discovery is basic. Review all block interactions, moderation appeals, child privacy and invitation abuse. |
| 4 · Learning management | Teacher and guardian views, enrollments, assignments, timed class contests, first attempts and CSV score export | Membership access and contest start tested. Reports use practice attempts. The classroom contest is a timed assignment. Guardians control multiplayer and groups independently. Direct arena enrollment and longer-term report history remain partial. |
| 4 · Administration | Role checks, suspensions, moderation, approval, review pool, reports, cancellation, seasons, achievements, AI quota, analytics and audit | Administrative tests passed. Verify complete moderator and administrator browser journeys. Settings and operational controls have limited scope. |
| 5 · Integration | Same-origin API forwarding, bilingual workspace routes, versioned migrations, disposable-database builds, live duplex journey and CI deployment checks | The local gates below passed. Release remains blocked by external checks and open product gaps. |

## Historical evidence before stabilization

- Maven clean verify on Java 21 completed in 48.218 s. Of 26 tests, 25 passed and the Docker-specific database repeat was skipped. Flyway validated 14 migrations against disposable PostgreSQL 19. Flyway warned that this server is newer than its verified range. Repeat against the deployment version in CI.
- Security and data checks cover verification, recovery, scoped content, classroom membership, moderation roles, moves, settlement, hidden answers and authorized room subscriptions. Readiness and CSRF returned 200, anonymous admin and game history returned 403. A live browser verified mail through a loopback SMTP listener, signed in, played, read rewards and signed out. External SMTP is unverified.
- A first proxy test received no socket frames. The origin allowlist and initial membership notification fixed this. A signed-in browser received five events and concurrent friendly answers produced scores 0 and 100. Two additional ten-room checks verified all twenty results. See [memory and timing](../operations/MEMORY_BUDGET.md).
- npm ci, TypeScript, the production build, Chromium installation and all three standard Playwright tests passed. The navigation suite ran without the API and logged proxy connection failures. The separate [live journey](../../frontend/tests/live-room.cjs) used both running services. Forty-eight signed-out layout checks covered eight routes in two locales at 390, 768 and 1440 pixels. No page exceptions, wrong document direction or horizontal viewport overflows were detected. Full keyboard, screen reader and permission-state coverage remains open.
- npm audit returned zero findings. A targeted Git pattern scan found no private-key headers or matching GitHub, AWS or provider keys in the application commit. Docker Desktop failed to start. Local image builds, Compose startup and Testcontainers remain unverified. The workflow includes Gitleaks, Trivy, Compose readiness checks and the live match. Git push succeeded. The GitHub connector returned 404 for Actions and the CLI lacked a login. Hosted results remain unknown.
- The current verification above supersedes this historical run. External AI quality, email receipt, sustained load, independent review and rollout remain open.

## Operator references

[Local startup and environment](LOCAL_SETUP.md) · [Verification commands](TESTING_STRATEGY.md) · [Deployment](../operations/DEPLOYMENT.md) · [HTTP and WebSocket contract](../architecture/API_CONVENTIONS.md) · [Schema](../architecture/DATA_MODEL.md)

[Arabic landing](../design/ar-EG390.png) · [Creator studio](../design/studio-mobile.png) · [Learning](../design/learn-mobile.png) · [Live turn](../design/round-mobile.png) · [Rewards](../design/rewards-mobile.png) · [Community](../design/community-mobile.png)

## Implementation history

The phase labels identify scope. Independent components landed in parallel. Apply commits in Git order for migration compatibility.

- 8f81fd3 Phase 1: align five delivery gates and route container API traffic
- e8a807a Phase 1: add versioned curriculum and owner-scoped content library
- 4135de2 Phase 1: persist accounts, secure sessions and email confirmation workflows
- 907b497 Phase 2: add private practice history, topic accuracy and due reviews
- 9597d84 Phase 1: connect localized accounts and creator studio to Spring APIs
- 29569ed Phase 2: queue source-based generation and validate provider output
- 73c93d6 Phase 3: lock timed game snapshots, accept unique moves and notify room members
- 6f33e9e Phase 2: connect practice, review, AI jobs and private draft approval
- 1f15ce1 Phase 3: localized arena, lobby, invitations, live rounds and results
- d04ecd6 Phase 4: add community discovery, classroom assignments and family reports
- 0ba27b6 Phase 4: enforce role-gated administration, audit changes and monitor generation
- 3d01a21 Phase 5: display question identifiers for game setup and load further studio pages
- b72db69 Read PostgreSQL average ratings as double precision
- e5e796c Phase 4: settle match rewards, respect blocks and support staggered challenge starts
- 63c5bf1 Phase 5: race four submissions and refresh bilingual responsive captures
- 99bfbaf Phase 5: time classroom contests, export results and strip image metadata
- 563c8a8 Phase 5: administer bilingual season windows and achievement thresholds
- 4eb7b7c Phase 5: integrate achievement progress, season windows and public ranking filters
- 89de832 Phase 5: advance knockout brackets, persist adventure checkpoints, configure bots and replay matches
- bae12b6 Phase 5: validate the frontend socket origin and acknowledge room membership before updates
- 184b58b Phase 5: rekey quiz imports atomically and exercise live duels and container readiness in CI

## Backend experience phase 1

[Implementation and evidence](BACKEND_REFACTOR_01.md) · [HTTP contracts](../architecture/API_CONVENTIONS.md#backend-experience-phase-1) · [V17 model](../architecture/DATA_MODEL.md#v17-navigation-and-archival)

Backend clean verify completed in 53.858 seconds with 47 passing, zero failures, zero errors and one container-only skip. Fresh Flyway V1–V17 and a representative V16 upgrade passed on disposable PostgreSQL. The upgrade preserved a private question's original ID, parent, answers, owner and result. No frontend work or subsequent backend phase is included.

## Phase 2 checkpoint

[Mode acceptance, measured tests and outstanding work](BACKEND_REFACTOR_02.md) · [Chromium evidence](../design/PHASE_02_GALLERY.md) · [Operating contract](../architecture/API_CONVENTIONS.md#game-experience-phase-2) · [Migrations](../architecture/DATA_MODEL.md#phase-2-persistence)

Fresh PostgreSQL 18.7 applied V1–V20 in 0.659 seconds of Flyway execution. The V17 upgrade was also exercised on a separate disposable database. A complete local verify counted 57 tests, 56 passed and one conditional container test skipped. The [web checkpoint workflow](https://github.com/AbdulrhmanHelmy/Gaweb/actions/runs/53146871979) succeeded, including the PostgreSQL service, browser checks, security gates and backup restoration.

## Phase 2 · Discovery to match setup

See the [setup contracts and measurement notes](SETUP_02.md) and [real-backend captures](../design/phase-02/setup/). Local Maven verification discovered 60 tests, with 59 passing and one conditional skip. Playwright passed 12 of 12. The production build, TypeScript and one live two-client room passed. Chromium checked 36 bilingual views and submitted two setup flows. [Setup implementation on GitHub Actions](https://github.com/AbdulrhmanHelmy/Gaweb/actions/runs/53168601201) passed Maven verification with 60 of 60 tests and Playwright with 12 of 12. The live two-player room passed in 4,775 ms including countdown. The dependency audit, production build, container smoke test, archive restoration, secret scan and filesystem scan passed.

## Phase 2 · Multiplayer and rated settlement

[Room rules, thresholds, measured results and gaps](MULTIPLAYER_02.md). Disposable PostgreSQL verification passed 67 tests with one container-only skip. All 12 browser tests passed on rerun. Ten concurrent rooms finished in 7,699 ms. Two verified players joined one rated match concurrently. Ten rounds settled at 1,000–0 with ratings 1,016 and 984. Phase 2 remains open.

## Phase 2 · Recovery follow-up from 4e20719

[Invitation collision, queue fairness and reconnect results](MULTIPLAYER_02.md#multiplayer-recovery-acceptance--follow-up-to-4e20719). Seven collisions then success and eight collisions then rejection passed. All 25 expected pairs across five timed waves matched behind 26 isolated tickets. Both clients recovered across all seven room modes and replayed moves received HTTP 409. Local Maven passed 70 with one conditional skip. Playwright passed 12/12. Phase 2 remains open.

## Phase 2 · Milestone B verification

[Pair settlement, draw rules and live results](MULTIPLAYER_02.md#phase-2--milestone-b). Maven clean verify on disposable PostgreSQL discovered 76 tests. 75 passed, including all 35 Arena tests, with one conditional Testcontainers skip. The initial workspace JAR was locked, so the build ran on a copy of the same source and POM. The first cleanup regression run passed its tests and encountered another packaging lock from the live server. Stopping the disposable services and repeating clean verify passed. Flyway reached V25 from an empty database and from V22. TypeScript, production build and 12 browser checks passed. The live evidence covers simultaneous submissions, disconnected settlement, reconnects, ten concurrent rooms and ranked rewards. Remote acceptance requires the matching push workflow to finish successfully.

## Phase 2 · Milestone C · Exam and Adventure

Starting revision `953d9f9`. Implementation checkpoints `73ad0f5` and `e8462f9`. All local database checks used a new loopback PostgreSQL cluster. The test build used the same backend sources and POM in an isolated directory because the workspace JAR was locked. The browser used ports 3397 and 8397 because the standard ports were occupied.

### Exam acceptance

Each new game stores the question wording, media, choices, answers and available explanation at creation. A flagged draft belongs to the authenticated host. The game API accepts zero-based question and option indices, including an empty selection to clear a response. The final report counts unanswered questions separately. Accuracy is correct answers divided by total questions, and a correct answer earns 100 points. The optional total timer uses the configured 5–120 seconds. Untimed attempts have a null deadline. Both start immediately. The worker checks deadlines every three seconds, including after JVM startup. Scoring uses the deadline as the latest completion time.

The authenticated journey checked cross-account denial, editing out of order, clearing, flag persistence, hidden solutions and explanations, a partial submission, simultaneous submits and rejection of later edits. The live check exposed an omitted JSON flag and an immediate submission duration mismatch during the old countdown. The corrected run returned identical reports on concurrent submission and reload. PostgreSQL recorded one result per submitted attempt. A five-second attempt earned 100 points in five recorded seconds. A worker integration test checked the result table before any view request.

V25 finished attempts retain their recorded outcome and legacy review while available. V25 stored correctness without the selected options or draft flags. Those selections and completion durations cannot be recovered. Existing sequential attempts without a V26 record retain the old lifecycle and retention window.

### Adventure acceptance

Each user has a route per source, filter combination and requested length. The first selection creates a version 1 snapshot with ordered educational content IDs. Each question is one stage. A correct answer advances the checkpoint. A miss ends the run. Replaying earlier stages preserves the highest cleared stage. The selector opens before the stage clock starts for configured games. Explicit ID decks retain the direct start behavior.

An edited question keeps its original snapshot. The server checks the current educational pool on creation, viewing, stage selection and answering. Archival, deletion or revoked access blocks a route containing an unavailable stage. Restoring access restores the checkpoint. The route does not substitute another randomly chosen question. The ranked pool is separate. The service copies a legacy checkpoint only for an exact V25 deck fingerprint. Other legacy rows stay in the adventures table. A hash alone cannot identify an old source or reconstruct an expired deck. This release creates the initial version and has no automatic content refresh.

The live client created three runs with one route ID, rejected another account and a locked stage, cleared the first stage, replayed it and continued at stage two. A separate run stopped and restarted the application JVM. After signing in again, the user saw the same draft answers, review flag, route ID and checkpoint. The PostgreSQL integration suite also exercised private ownership, frozen edits and archive/restore.

### Local checks

- Flyway applied V1–V27 on an empty database. An independent Flyway target of V25 upgraded to V27 with two migrations. A custom archive restored into a separate database for the queue test.
- Maven clean verify discovered 80 tests. 79 passed including 39 Arena tests. The conditional Docker database test skipped. Docker was unavailable. The full run included account and administrative access checks.
- npm ci, TypeScript with no emit, the production build, Chromium installation and 12/12 Playwright checks passed. npm audit reported zero vulnerabilities. The new game journeys used authenticated Playwright API contexts. The browser suite covered existing navigation and setup in both locales.
- Ten friendly rooms took 6,582 ms including countdown. Three Royale players exercised simultaneous moves and a disconnected deadline. Friendly, Team, Royale, Room, Tournament and Async passed two-client recovery, replay rejection and settlement. Ranked reconnect and settlement produced 1,000–0 and ratings 1,016 and 984. The local result query found zero duplicate game/player groups.
- The wall-clock queue fixture paired 25 matches across five waves in 34.039–34.269 seconds. All 26 incompatible tickets remained isolated. The duplicate membership and timing checks passed. GitHub Actions runs the container, secret and filesystem checks separately.
