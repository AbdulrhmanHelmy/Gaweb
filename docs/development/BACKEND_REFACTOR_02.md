# Phase 2 • gameplay verification checkpoint

Scope is open. [Browser captures](../design/PHASE_02_GALLERY.md) and [design review](../design/GAMING_DESIGN_REFERENCES.md) accompany the changes. The app uses the existing Spring process, game lock, questions service, PostgreSQL snapshots and session security.

## Checkpoints

- Survival and source selection, question visibility, grade order V18 and presence ordering.
- Atomic publication of a topic with a bounded selection of its own questions. The content service retains adult checks, version history and moderation reset.
- V19 persists group sides. New teams shuffle before assigning sides, with a difference of at most one participant. Existing active teams retain the former assignment. Card practice is untimed. Adventure progress uses a digest of serialized rounds. Legacy routes remain in storage and existing clearance may require replay.
- Catalog returns mode source requirements and multiplayer restrictions. Dashboard activity comes from server sessions. Expired, cancelled and elapsed matches are excluded from the summary using mode deadlines.
- V20 creates nullable unique room invitations. Short codes enter through the same membership and spectator checks. Exam review is returned after completion only. Daily uses a fixed server duration and returns an existing active attempt for the day.
- The sign-in route opens play. The dashboard includes resume, player statistics, 15 illustrated entry points and a content picker. Topic authoring links into play. The AI draft review remains on the learning route.

## Measured evidence

On isolated loopback PostgreSQL, the initial 19-test run created V17. Subsequent test runs applied V18, V19 and V20. A separate clean verification on the upgraded database reported 57 tests, 56 passed, zero errors, zero failures, one opt-in container test skipped, in 65 seconds. The production Next build and TypeScript check passed. The seven browser cases passed in 10.2 seconds on an alternate port because 3000 was occupied. The sign-up test checks that the guardian email field is gone and registration remains disabled for a minor. Room test fixtures now supply dashboard context.

The live room script ran on the earlier V18 checkpoint with ten simultaneous rooms and two local verified accounts. It took 7,554 ms including countdown and exercised socket refreshes, reloads and concurrent answers. It does not measure a sustained workload or percentile response times. The later browser captures exercised both lobby clients on the live API. The private topic test created a draft, saved options, selected it by title, played the prompt and reached results. SMTP was local. No real provider delivery was tested.

## Mode acceptance

All fifteen reached a question in a browser. The following checks still matter for acceptance.

| Mode | Observed or tested | Open verification or implementation |
| --- | --- | --- |
| CLASSIC | Private authored round through results | More sources, pacing and richer feedback |
| RANKED | Two-account pairing and private prompts | Queue expansion, automatic start and complete rated outcomes |
| FRIENDLY | Ready, start, reconnect and concurrent scoring | Versus sequence and final comparison |
| BOT | Simulated difficulty, score and rematch | Independent pacing and end-state validation |
| SPEED | Server deadline and countdown | Immediate settlement when idle and load testing |
| SURVIVAL | Lives, replay rejection, timeout and exhaustion | Extended-deck performance |
| TEAM | Stored sides, reconnect and pooled score | Uneven teams and group outcome verification |
| ROYALE | Knockout on a miss and survivor count | Ties, disconnected survivors and simultaneous elimination |
| ROOM | Short invite, lobby and cancellation test | Capacity and reconnect under contention |
| DAILY | Server date and attempt reuse | Reward farming and content freeze across moderators' changes |
| TOURNAMENT | Bracket, bye and knockout tests, random equal-outcome draw | Multi-question rounds and broadcast of advancement |
| ADVENTURE | Checkpoint recovery and content-based key | Legacy route mapping and visual map |
| CARDS | Untimed reveal, self-assessment and flip | Queue for missed cards and reward isolation |
| EXAM | Delayed feedback and completed review | Free navigation and explicit final submission |
| ASYNC | Independent joins and expiring invite link | Targeted, durable invitation lifecycle and final comparison |

## Safety and open work

Verified players retain existing consent, suspension, spectator, blocking and age checks. Normal registration no longer collects an adult email. Registration for minors is paused in the web UI. Existing consent links and linked-account permissions remain available. A replacement consent policy and age assurance are unresolved.

The gallery does not establish complete Arabic and English parity for every journey. Curriculum hierarchy, creator review, private multiplayer sharing policy, animation and accessibility review, public activity estimates, result presentation and the original fifteen-mode acceptance gate remain open. The container-only test, sustained memory limit, final production performance and provider generation need separate evidence. Phase 3 economy, seasonal refinements and advanced fraud rules remain deferred.

## Curriculum follow-up and repeat verification

The source picker starts with grades, walks visible child nodes, offers an eligible parent as a complete section and prevents submitting a zero-count selection. The backend test exercises seeded children and a rejected non-curriculum parent. The browser case uses routed fixtures for selection and checks the submitted source. The actual syllabus is still limited to the material present in storage. The requested scope picker is limited to solo modes. Classifying provenance and filtering inappropriate shared material require additional checks before opening custom multiplayer decks.

A separate PostgreSQL 18.7 database started with an empty schema. Flyway applied twenty migrations. The full rebuild after the browser changes completed with 57 tests discovered, 56 passed and one container skip in 72 seconds. The production web build passed TypeScript and prerendered 11 routes. The logged live service was stopped before these browser regression cases to release the Windows jar handle. The mock suite therefore logged connection refusals for background API requests. The screenshots used real services on the earlier builds.

The expanded production browser suite passed 8/8 in 11 seconds after the curriculum test was changed to target the named level control. Its first run reached the required empty selection while the grade request was still loading. The selector fix ensures the test waits for the intended component. No tests were disabled.
