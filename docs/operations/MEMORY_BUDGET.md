# Baseline

One Windows Java 21 launch with -Xmx256m against local PostgreSQL took 12.614 s (14.021 s JVM elapsed). Working set after readiness was 230445056 bytes, about 220 MiB. This initial sample predates the final error advice and explicit Flyway history schema. Four pooled connections limit idle overhead. Validate peak RSS under load before setting container limits.
