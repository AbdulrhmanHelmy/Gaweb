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

## Backend experience phase 1

Use the existing authenticated session and CSRF flow. All paths below are relative to `/api`. IDs are stable references. Preserve them as 64-bit values. Render the requested locale independently of content language.

| Request | Contract |
| --- | --- |
| GET /dashboard | User, statistics, platform, recent matches, resumable sessions, recently practiced and owned topics, catalog, and grade recommendations. Null means unavailable. |
| GET /games/catalog | Fifteen engine IDs with Arabic and English labels and descriptions, category, player limits, multiplayer, rating and availability metadata. |
| POST /presence/heartbeat | Empty body every 30 seconds. Repeats within five seconds return 429. |
| GET /presence/summary | Aggregate only. Example response below. |
| GET /curriculum/{group} | Use countries, stages, years, grades, branches, terms, subjects, units, lessons or topics. Optional parentId and zero-based page. |
| GET /curriculum/nodes/{id} | A visible node with parent, localization, order, publication, child flag, provenance, accessible question count and languages. |
| GET /topics | scope=MINE, PUBLIC, SHARED, SAVED or CURRICULUM. Filter with q and language, sort by updated, title or recent. Zero-based page, size 1–100. |
| POST /topics | Create a draft. Optional initial questions save atomically. Omit questions for an empty topic. |
| GET, PATCH, DELETE /topics/{id} | Read metadata, edit with version, or archive with ?version=1. PATCH published and visibility for release or withdrawal. Use detach to clear the parent. |
| PUT /topics/{id}/access | Replace the restricted audience with `{"emails":["reader@example.invalid"]}`. Empty list revokes grants. |
| POST /topics/{id}/duplicate | Private draft copy of eligible questions, up to 100. |
| GET /topics/{id}/questions | q and page, 50 per page. Answers and explanations are omitted or null outside editing. |
| POST /topics/{id}/questions | One question object. Set published independently of the topic. |
| POST /topics/{id}/questions/bulk | A questions array in an object, 1–100 items per transaction. |
| PUT, DELETE /questions/{id} | Replace a question with its version or archive with ?version=1. Change displayOrder to reorder. |
| POST /questions/{id}/transfer | Send destinationId, version and copy. A copy starts as a draft. |

Example heartbeat summary with no qualifying activity

```json
{"onlineUsers":0,"activeMatches":0,"presenceWindowSeconds":90,"measuredAt":"2026-12-31T12:00:00Z"}
```

Example topic creation

```json
{
  "title":"Java",
  "language":"en",
  "visibility":"PRIVATE",
  "questions":[{"type":"MCQ","text":"Which keyword extends a class?",
    "options":["extends","implements"],"correctAnswers":[0],"difficulty":"EASY"}]
}
```

The response includes the new topic ID, version, owner, questionCount, visibility, publication and moderation state. Use the ID to fetch the authoring list. A question response excerpt might be `{"type":"MCQ","correctAnswers":[0],"published":false,"version":1}`. Answer indices start at zero. BOOLEAN accepts True/False or صح/خطأ in that order. MULTIPLE requires at least two distinct correct choices. Difficulty is EASY, MEDIUM or HARD. Optional metadata includes explanation, hint, HTTPS image, math, tags, language and displayOrder.

A topic accepts description, category, tags, reusable and either curriculumId or parentTopicId. PRIVATE is the default. PUBLIC permits discovery, UNLISTED requires a direct link and RESTRICTED requires an access grant. Every ancestor must allow the viewer. Use existing community reactions to save discoverable topics.

New content errors include a code and a fields array when relevant. Examples include TOPIC_NOT_FOUND and QUESTION_NOT_FOUND (404), DUPLICATE_QUESTION and VERSION_CONFLICT (409), INVALID_QUESTION, DUPLICATE_ANSWER and INVALID_CURRICULUM_SELECTION (400). Authentication, authorization and heartbeat throttling use 401, 403 and 429. Resolve version conflicts by reading the current revision before retrying.
