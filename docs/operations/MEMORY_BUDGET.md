# Baseline

One Windows Java 21 launch with -Xmx256m against local PostgreSQL took 12.614 s (14.021 s JVM elapsed). Working set after readiness was 230445056 bytes, about 220 MiB. This initial sample predates the final error advice and explicit Flyway history schema. Four pooled connections limit idle overhead. Validate peak RSS under load before setting container limits.

## Integration sample

The final Java 21 process started in 11.461 s (12.579 s JVM elapsed) against disposable PostgreSQL on Windows with -Xmx256m. After ten concurrent friendly matches its working set was 271,638,528 bytes. After a second ten-room run its working set was 289,288,192 bytes (276 MiB) and private memory 325,144,576 bytes (310 MiB). This excludes Node, the browser and the database. The JVM heap cap applies only to heap.

Both tests reused two accounts, one browser socket per room and one approved question, including the server countdown. Elapsed time from lobby creation to the last result was 6.720 s and 6.156 s respectively. No sustained-load or multi-host capacity claim follows. The API caps the pool at four connections. Generation uses one worker and eight waiting slots.
