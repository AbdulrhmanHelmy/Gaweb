# Run locally

Copy .env.example to .env and set a unique DB_PASSWORD. Run docker compose up --build from the root. Visit http://localhost:3000 and http://localhost:8080/actuator/health/readiness.

For native development create a PostgreSQL database named gaweb. Export DB_USER, DB_PASSWORD, DB_URL=jdbc:postgresql://localhost:5432/gaweb and SPRING_PROFILES_ACTIVE=dev. Run mvn spring-boot:run in backend using JDK 21 and Maven 3.9+. In frontend use Node 24, run npm ci then npm run dev.

## Integrated application

Use a dedicated database. Start the API on port 8080 before the web server on 3000. Next forwards /api including the live room endpoint to API_ORIGIN, which is set at build time. Use the same host for all browser requests.

Set SPRING_MAIL_HOST and SPRING_MAIL_PORT to a development SMTP inbox. For authenticated SMTP also supply SPRING_MAIL_USERNAME and SPRING_MAIL_PASSWORD and configure STARTTLS per relay. Set GAWEB_ORIGIN to the frontend origin and GAWEB_FROM to the sender. Open /account, register, then open the emailed verification link and confirm. Minor registration also requires consent by a verified parent.

After verification an operator can bootstrap a trusted adult using a parameterized update of gaweb.accounts, setting role to ADMIN and incrementing session_version for a specific verified, non-minor id. Sign in again. Use /admin for subsequent role changes.

For generation configure GAWEB_AI_KEY, GAWEB_AI_URL (HTTPS chat completions endpoint) and GAWEB_AI_MODEL in the backend environment. Choose a model that accepts each source format you enable. Never prefix these with NEXT_PUBLIC_. Remove private and identifying data from all uploads, especially PDF documents.

Try the public practice questions 4, 5 and 6. Create a private game in /play, share its link with a signed-in second player, mark both ready and start as host. Use /community for invitations and teacher assignments. Use /rewards for score history and leaderboard filters.
