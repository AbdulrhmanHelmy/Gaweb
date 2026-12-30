# Planned capabilities

### Identity and Accounts
- Authentication and registration.
- Account verification and password recovery.
- User profiles and avatars.
- Role-based permissions.
- Student, teacher, content creator, parent, moderator, and administrator capabilities.
- Privacy settings and age-appropriate safety.

### Educational Curriculum
- Egyptian primary, preparatory, and secondary education.
- Academic years, grades, terms, subjects, units, lessons, and topics.
- Curriculum versioning.
- General non-school educational topics.
- Flexible support for additional countries and curricula.

### Question Management
- Multiple choice.
- True or false.
- Multiple select.
- Extensible support for future question types.
- Question explanations and hints.
- Difficulty levels.
- Images and mathematical expressions.
- Question banks and reusable question references.
- Topics, folders, tags, and quizzes.
- Draft and published states.
- Public, private, unlisted, and restricted visibility.
- Import, export, duplication, versioning, and moderation.

### AI Integration

Implement the future AI system using interchangeable external LLM API providers.

Initial workflow:

1. Accept user text, topic, image, or supported document.
2. Validate and safely process the input.
3. Build a versioned prompt.
4. Send the input and prompt to the configured LLM provider.
5. Receive structured JSON containing generated questions.
6. Validate the response against a defined schema.
7. Validate question structure and answer references.
8. Detect duplicates.
9. Allow the user to review and edit generated questions.
10. Save approved questions into the selected question bank.

Do not implement RAG, AI agents, fine-tuning, or vector databases initially.

Include provider abstraction, usage limits, token tracking, file security, timeouts, error handling, privacy controls, prompt injection mitigation, and prompt versioning in the architecture.

Treat AI-generated content as untrusted until validated and reviewed.

### Gaming
- Classic Quiz.
- Ranked Duel.
- Friendly Duel.
- AI Opponent.
- Speed Run.
- Survival.
- Team Battle.
- Battle Royale.
- Private Rooms.
- Daily Challenges.
- Tournaments.
- Adventure Mode.
- Flashcards.
- Exam Mode.
- Asynchronous challenges.

Use straightforward, familiar game rules.

All game modes must eventually share an extensible server-authoritative Game Engine.

The backend must control timers, scoring, answer validation, match state, and final results.

Support reconnecting, matchmaking, question snapshots, duplicate submission prevention, and anti-cheating mechanisms.

### Gamification
- Experience points.
- Levels.
- Competitive rating.
- Ranked leagues.
- Global leaderboards.
- Grade and subject leaderboards.
- Seasonal and weekly rankings.
- Achievements.
- Virtual cosmetic rewards.
- Match history.

Separate educational progress, experience points, and competitive rating.

Do not implement pay-to-win mechanics.

### Community
- Public content discovery.
- Search and filtering.
- Bookmarks.
- Creator profiles.
- Content sharing.
- Friends and private groups.
- Safe reactions.
- Content reporting and moderation.

Avoid unrestricted communication features for children.

### Learning and Classrooms
- Learning progress.
- Subject performance.
- Mistake review.
- Personalized practice.
- Teacher dashboards.
- Classrooms.
- Assignments.
- Student reports.
- Educational competitions.
- Parent controls with appropriate authorization.

## Delivery traceability

The [acceptance matrix](../development/VERIFICATION.md) maps this catalog to implementations and outstanding work. Coverage of a feature family does not certify every case. Preserve the complete approved scope through integration. Include guardian consent, content language independent of UI locale, restricted sharing, competition isolation, job cancellation, private learning reports, cosmetic-only rewards, invite-only challenges, teacher exports and role-checked operations in regression testing.
