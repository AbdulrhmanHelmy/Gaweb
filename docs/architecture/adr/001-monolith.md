# Accepted • Single JVM

The hosting budget favors one process and local transactions. Use package boundaries and PostgreSQL. Scaling replicas later will require explicit match ownership. Defer Redis until a measured requirement exists.

Keep moves, clocks, snapshots and final settlement in PostgreSQL. Serialize competing updates on the room row. Use WebSocket for refresh notifications after commit, and HTTP for authorized state and reconnects. This keeps answer keys off the event stream and permits a single small deployment. Limit each generation queue to the current process and fail interrupted work explicitly after restart.
