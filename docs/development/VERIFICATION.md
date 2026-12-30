# Gaweb integration and acceptance record

**Release decision — hold for further work.** All five phases have implementation commits. Product acceptance and operational sign-off remain open. This report covers the Spring monolith, Next frontend and shared PostgreSQL database on the main branch. The roadmap and feature catalog remain binding.

## Completion matrix

“Exercised” means the named path ran locally. “Partial” means additional behavior or acceptance work remains. A test for one path gives no assurance about every other flow in its row.

| Phase and scope | Shipped behavior | Evidence and remaining work |
|---|---|---|
| 1 · Identity | Register, verify, log in/out, reset, delete, avatars, profile visibility, consent, role and session checks | Local SMTP capture, verification and login exercised. Real mail delivery, underage journeys, retention and recovery abuse testing remain. |
| 1 · Education | Versioned Egyptian stages, school years, grades, terms, subject and topic trees, general topics, language metadata | Demonstration hierarchy and practice questions only. Verify curriculum coverage with educators. |
| 1 · Creator studio | Banks, folders, quizzes, choice, boolean and multiple answers, hint, explanation, tags, difficulty, image URL and formula fields, version history, publication and sharing, grants, search, bulk operations, JSON and reuse | Ownership, history and import tested. Include referenced questions in the same import. Rich formula rendering and consistent image presentation during matches remain partial. No guarantee of full localization for creator text. |
| 2 · AI | HTTPS provider adapter, text, topics, PDF, DOCX, TXT, PNG and JPEG, configurable prompts, bounded jobs, validation, duplicate detection, quota, token counts, cancellation and review into drafts | Malformed output, image processing and redaction tested. Provider response uses JSON mode with explicit Java shape checks. Formal schema interoperability, provider-side cancellation, granular progress and live generation remain open. PDF attachments go to the provider as supplied. |
| 2 · Learning | Per-topic accuracy, history, mistakes, practice, due reviews, generation of explanations and cards, source-based help | Practice tests passed. Review scheduling uses simple intervals. Evaluate instructional quality, mastery and provider behavior with real examples. |
| 3 · Solo | Classic, simulated opponent with difficulty, speed, survival, daily pool, adventure checkpoints, study cards and exam | Classic exercised in browser. Adventure and bot tests included. Daily content and rules need broader testing, unique daily reward policy and a larger reviewed pool. |
| 3 · Social play | Ranked pairing, friendly duels, teams, elimination, invitation rooms, tournament rounds, async clocks, invitations, ready checks, timers, results, replay and room refresh | Live duel and knockout tests passed. Full spectator journeys, automatic recovery for every disconnect, comprehensive anti-collusion controls and independent device coverage remain open. Ranked pairing uses an available waiting player. |
| 3 · Integrity | Frozen decks, server timing, member checks, turn uniqueness, transactional scoring, separate competition snapshots, post-commit socket notifications and HTTP refresh | Four concurrent identical attempts settled once. Room responses conceal ranked answer keys. Public practice sources can expose solutions before promotion, and repeated pools remain predictable. Rotate private questions and assess leakage before ranked launch. |
| 4 · Ranking | XP, levels, rating, optional country and grade, filtered public boards, subject and season filters, awards, activity days, virtual coins, avatars and match records | Settlement and ranking tests passed. Rating changes for completed ranked pairs only. League promotion, friends-only views, streak rules, farming resistance and stronger opponent matching need further work. |
| 4 · Community | Published discovery, social controls, safe reactions, saves, connections, blocking, reports, invitations, private groups and moderation | Reactions and blocking exercised. Creator discovery is basic. Review all block interactions, moderation appeals, child privacy and invitation abuse. |
| 4 · Learning management | Teacher and guardian views, enrollments, assignments, timed class contests, first attempts and CSV score export | Membership access and contest start tested. Reports use practice attempts. The classroom contest is a timed assignment. Direct arena enrollment, longer-term report history and granular family controls remain partial. |
| 4 · Administration | Role checks, suspensions, moderation, approval, review pool, reports, cancellation, seasons, achievements, AI quota, analytics and audit | Administrative tests passed. Verify complete moderator and administrator browser journeys. Settings and operational controls have limited scope. |
| 5 · Integration | Same-origin API forwarding, bilingual workspace routes, versioned migrations, disposable-database builds, live duplex journey and CI deployment checks | The local gates below passed. Release remains blocked by external checks and open product gaps. |

## Local acceptance evidence

- Maven clean verify on Java 21 completed in 48.218 s. Of 26 tests, 25 passed and the Docker-specific database repeat was skipped. Flyway validated 14 migrations against disposable PostgreSQL 19. Flyway warned that this server is newer than its verified range. Repeat against the deployment version in CI.
- Security and data checks cover verification, recovery, scoped content, classroom membership, moderation roles, moves, settlement, hidden answers and authorized room subscriptions. Readiness and CSRF returned 200, anonymous admin and game history returned 403. A live browser verified mail through a loopback SMTP listener, signed in, played, read rewards and signed out. External SMTP is unverified.
- A first proxy test received no socket frames. The origin allowlist and initial membership notification fixed this. A signed-in browser received five events and concurrent friendly answers produced scores 0 and 100. Two additional ten-room checks verified all twenty results. See [memory and timing](../operations/MEMORY_BUDGET.md).
- npm ci, TypeScript, the production build, Chromium installation and all three standard Playwright tests passed. The navigation suite ran without the API and logged proxy connection failures. The separate [live journey](../../frontend/tests/live-room.cjs) used both running services. Forty-eight signed-out layout checks covered eight routes in two locales at 390, 768 and 1440 pixels. No page exceptions, wrong document direction or horizontal viewport overflows were detected. Full keyboard, screen reader and permission-state coverage remains open.
- npm audit returned zero findings. A targeted Git pattern scan found no private-key headers or matching GitHub, AWS or provider keys in the application commit. Docker Desktop failed to start. Local image builds, Compose startup and Testcontainers remain unverified. The workflow includes Gitleaks, Trivy, Compose readiness checks and the live match. Git push succeeded. The GitHub connector returned 404 for Actions and the CLI lacked a login. Hosted results remain unknown.
- No real provider generation, external email delivery, backup restoration, sustained soak, supervised classroom pilot, independent penetration test or production rollout was verified. Monitor heap, sockets, file payloads, database growth and connection waits under representative load before setting capacity.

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
