# Run locally

Copy .env.example to .env and set a unique DB_PASSWORD. Run docker compose up --build from the root. Visit http://localhost:3000 and http://localhost:8080/actuator/health/readiness.

For native development create a PostgreSQL database named gaweb. Export DB_USER, DB_PASSWORD, DB_URL=jdbc:postgresql://localhost:5432/gaweb and SPRING_PROFILES_ACTIVE=dev. Run mvn spring-boot:run in backend using JDK 21 and Maven 3.9+. In frontend use Node 24, run npm ci then npm run dev.
