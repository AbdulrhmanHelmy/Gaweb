# Deployment

Build both Dockerfiles from their own directories. Supply DB_URL, DB_USER and DB_PASSWORD via runtime secrets. Omit the dev profile. Run behind TLS, restrict probes to the orchestrating host and check readiness before routing traffic. Back up PostgreSQL before migration. Roll back images only with compatible schemas or restore a tested snapshot.
