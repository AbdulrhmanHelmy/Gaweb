# Storage

V1 reserves gaweb. Flyway stores checksums in public.flyway_schema_history. Use a dedicated database. JPA validates on boot. Future question revisions reference curriculum versions and match snapshots retain their source revision. Keep XP, rating and learning records independent.

Flyway V2–V5 add identities, scoped links, content revisions, jobs and practice attempts. V6–V10 add immutable game decks, unique player moves, social relationships, classroom membership, review policy, settlement and independent join timestamps. V11–V14 cover progression, seasonal rules, ranking metadata and classroom windows. Results survive room cleanup. The rating trigger runs when a player finishes, under the game row lock. Scores and educational attempts use separate tables. Migrate a copy before promoting a release.

## V17 navigation and archival

Topics are BANK rows. Existing QUESTION children, numeric parent_id links, owner_key, language, access, revisions, reactions, AI review and moderation stay authoritative. Topic metadata and display order use content.data. V17 adds archived, created_at and updated_at. Legacy timestamps may be null. Archival hides the row and descendants while retaining IDs, historical attempts, revisions and match snapshots.

gaweb.visible evaluates the item and its ancestors for a viewer. The discoverable view requires effective public publication through the full path. The two new indexes cover active question title comparison within a parent and curriculum level filtering. V17 adds five demonstration branch nodes to the seeded secondary grades. Administrators use the existing CURRICULUM write path with parentId and data.level, ar, en and order. Existing demo years use YEAR. A course structure does not imply coverage or official review.

## Phase 2 persistence

V18 writes grade order to seeded curriculum metadata without changing identifiers. V19 adds nullable team membership to players and backfills running team rooms using their original order. V20 adds a nullable invitation column to games with a partial unique index. Invitations expire with the game. Existing UUID links remain usable. Team assignment is updated during the existing start transaction.

The game row contains the frozen deck resolved by the existing content module. Moves remain keyed by game, member and turn. Survival lives are computed from persisted misses under the room lock. Daily clients use the database date. The source is resolved again on rematch. Current adventure checkpoints refer to a digest of the frozen rounds. The original progress records are retained.
