# Runtime architecture

```mermaid
flowchart LR
Browser --> Next
Browser -->|health now, REST and WebSocket later| Spring
Spring --> PostgreSQL
Spring -. future generation .-> Provider
```

The public preview renders independently. Spring Boot 4.2.1 manages Java 21, Flyway, Hibernate and Testcontainers versions. Springdoc 3.3.1 serves development documentation. Next 16 and React 19 use Tailwind 4 and Motion with self-hosted fonts.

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

Keep provider credentials server-side. Enforce per-user quotas before requests, record actual token totals and cap retries. Isolate source text as data, disable tool execution and redact personal data before transmission. Reject unsupported signatures and oversized uploads. Expire temporary files after processing.
