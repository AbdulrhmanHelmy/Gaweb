# Deployment

Build both Dockerfiles from their own directories. Supply DB_URL, DB_USER and DB_PASSWORD via runtime secrets. Omit the dev profile. Run behind TLS, restrict probes to the orchestrating host and check readiness before routing traffic. Back up PostgreSQL before migration. Roll back images only with compatible schemas or restore a tested snapshot.

See [environment setup](../development/LOCAL_SETUP.md). Route /api/live/* with WebSocket upgrade and preserve same-origin session cookies. Run a single API instance. Job queues, socket subscriptions and servlet sessions reside in that process. Restarting invalidates sessions and marks interrupted jobs failed. Keep secret values in the runtime environment. Limit multipart bodies at ingress and require secure session cookies behind TLS. Verify mail delivery and a real generation with sanitized input before enabling invitations.
