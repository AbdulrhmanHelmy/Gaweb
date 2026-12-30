# HTTP

Use GET /actuator/health/{liveness,readiness}. Readiness includes database connectivity. With dev active open /swagger-ui/index.html. Reserve /api/v1 for DTOs. Use @Valid on request bodies and Jakarta constraints on fields. ApiErrors uses Spring ProblemDetail for MVC exceptions. Use 400 for invalid input and 403 for forbidden access. Security filter denials may have empty bodies.

The current browser API uses /api. Fetch GET /api/auth/csrf with the session cookie, then send the returned token in X-CSRF-TOKEN for each write. Obtain a fresh token after a session change. The frontend request helper handles JSON and multipart bodies.

| Prefix | Responsibility |
|---|---|
| /api/auth | Registration, consent, recovery, login, profile and deletion |
| /api/content | Owner-scoped library, curriculum and revisions |
| /api/ai | Multipart generation jobs, status and cancellation |
| /api/learning | Practice answers and review queue |
| /api/games | Create, join, ready, start, play and read results |
| /api/live/{code} | Authorized room changes over WebSocket. Re-fetch the game after a notification |
| /api/community and /api/circles | Discovery, social controls, memberships, contests and family reports |
| /api/rewards | XP, public rankings and cosmetics |
| /api/admin | Audited management actions and policy changes |

Treat conflict responses during play as a signal to reload the current turn. Submit turn and a set of zero-based choice indices. Server time determines acceptance.
POST /api/content/import accepts up to 100 items. It rewrites included parents and quiz links as a single transaction. Include every referenced question. Missing external parents become root items. All imported content starts as private drafts.
