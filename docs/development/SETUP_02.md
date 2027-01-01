# Phase 2 · Game discovery through match creation

From /play, opening a cover shows mode rules, supported sources and settings. The game query selects the cover on reload. The browser history retains the path and filter choices. Existing topic links open Classic. Join links, active sessions and results keep their original destinations.

## Setup rules

| Mode | Contract |
| --- | --- |
| Classic | Solo, timed questions |
| Ranked | Two eligible opponents, ten isolated competition questions at 20 seconds each |
| Friendly | Two eligible players, reviewed public material |
| Bot | Solo against a simulated opponent with 35%, 65% or 90% accuracy |
| Speed | Single total clock |
| Survival | Three lives |
| Team | Automatic assignment to two sides |
| Royale | A missed answer eliminates the player |
| Room | Host invites players by code |
| Daily | Server calendar, up to ten reviewed questions at 30 seconds each |
| Tournament | One question per knockout round, capacity bounded by the deck |
| Adventure | Total clock and stable route for checkpoints |
| Cards | Self-assessment without an answer timer |
| Exam | Review after completion |
| Async | Individual start times within a seven-day invitation window |

The game API accepts the previous request shape. New configured games request 1–30 questions with optional language and difficulty filters. The scope comes from the selected topic or curriculum node. Multiplayer uses public reviewed questions, with existing account and guardian checks. Private owner content and explicitly shared collections are limited to solo practice. The general deck draws from the reviewed public catalog. A ranked game always uses the entire approved competition scope. No subject selector is offered for ranked play. When the competition store has fewer than ten questions matchmaking is unavailable.

## Measurements

- A fresh disposable local PostgreSQL database applied V1–V21. Maven clean verify discovered 60 tests, 59 passed and the conditional container test was skipped. One transactional test creates a round for each of the 15 modes. The suite covers private access, question filters, insufficient content, snapshots, invalid settings and competitive isolation.
- TypeScript no-emit and Next production compilation passed. A clean npm install used an isolated copy of the frontend after Windows locked native modules in the existing install. Playwright passed 12 of 12 tests, including one mobile loop over all 15 modes. Routed browser tests exercise curriculum selection, browser back, private topic filtering and ranked creation.
- The live test used loopback SMTP and the disposable API on alternate ports 13348 and 18348. Classic and Friendly creation succeeded. One additional two-account friendly room completed with both scores checked in 4,852 ms including countdown. The ranked setup used ten test records in the isolated competition table. No rating game was played in the screenshot run.
- [36 browser captures](../design/phase-02/setup/) cover details, content and settings in Arabic and English at 390 and 1440 px for Classic, Friendly and Ranked. The run checks viewport overflow on each page. Arabic and English samples were visually inspected.
- Local PostgreSQL was newer than Flyway’s tested range. Full curriculum coverage depends on published data. Production data was never used. CI results are recorded separately in [verification](VERIFICATION.md).
