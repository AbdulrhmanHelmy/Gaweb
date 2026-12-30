# Storage

V1 reserves gaweb. Flyway stores checksums in public.flyway_schema_history. Use a dedicated database. JPA validates on boot. Future question revisions reference curriculum versions and match snapshots retain their source revision. Keep XP, rating and learning records independent.

Flyway V2–V5 add identities, scoped links, content revisions, jobs and practice attempts. V6–V10 add immutable game decks, unique player moves, social relationships, classroom membership, review policy, settlement and independent join timestamps. V11–V14 cover progression, seasonal rules, ranking metadata and classroom windows. Results survive room cleanup. The rating trigger runs when a player finishes, under the game row lock. Scores and educational attempts use separate tables. Migrate a copy before promoting a release.
