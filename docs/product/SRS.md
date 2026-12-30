# Software requirements

The [catalog](FEATURE_CATALOG.md) defines the functional scope. Each section below inherits every item in its matching catalog entry.

- FR-1 • Identity and Accounts — Phase 1
- FR-2 • Educational Curriculum — Phase 1
- FR-3 • Question Management — Phase 1
- FR-4 • AI Integration — Phase 2
- FR-5 • Gaming — Phase 3
- FR-6 • Gamification — Phase 4
- FR-7 • Community — Phase 4
- FR-8 • Learning and Classrooms — Phase 2 and 4

## 4. Branding and UI Requirements

Product name: Gaweb.

Arabic name: جاوب.

The primary interface language must be simple Egyptian Arabic, with complete English support.

Examples:
- يلا نلعب
- العب ضد صاحبك
- اعمل أسئلتك
- اختار المادة
- عاش! إجابة صح
- ترتيبك
- أسئلتي
- مستواك

Implement proper internationalization from the beginning.

Requirements:
- Arabic RTL.
- English LTR.
- Locale persistence.
- Independent question-content language.
- No hardcoded interface strings.
- Responsive layouts.
- Accessible typography.
- Keyboard navigation.
- Reduced-motion support.
- Modern, energetic, age-neutral gaming identity.
- High-quality animations and interaction feedback.
- Avoid childish design.
- Avoid generic enterprise dashboard aesthetics.
- Avoid traditional school website aesthetics.

Initial brand colors:
- Primary: #635BFF
- Energy: #FFB800
- Success: #19C37D
- Challenge: #FF5470
- Ink: #17182C

Create a coherent visual identity using these colors as an initial direction. Ensure accessible contrast.

## 5. Engineering Standards

- Follow SOLID principles and appropriate design patterns.
- Prefer clear architecture over unnecessary abstraction.
- Use explicit module boundaries.
- Keep controllers thin.
- Separate persistence models from public API contracts.
- Use DTOs and validated requests.
- Use consistent error responses.
- Never expose secrets or correct competitive answers to clients.
- Use database migrations for schema changes.
- Use secure defaults.
- Avoid unnecessary inline comments.
- Use descriptive names and self-documenting code.
- Keep architecture explanations in dedicated documentation.
- Do not leave fake implementations, misleading test results, or unexplained placeholders.
- Do not introduce unnecessary dependencies.
- Include automated tests for every implemented business feature.
- Maintain an academic-quality engineering documentation structure.

## Release constraints
### Critical architectural constraint

Do not use microservices.

The entire backend must run as a single Spring Boot application and a single JVM process.

Organize the application into independently structured internal business modules with explicit boundaries. Avoid unnecessary infrastructure, excessive dependencies, premature abstractions, and memory-heavy configurations.

Memory efficiency and low-cost hosting compatibility are fundamental requirements.

Do not introduce Kafka, Kubernetes, Elasticsearch, vector databases, service discovery, or an API gateway.
