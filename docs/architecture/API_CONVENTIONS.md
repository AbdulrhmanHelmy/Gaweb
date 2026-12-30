# HTTP

Use GET /actuator/health/{liveness,readiness}. Readiness includes database connectivity. With dev active open /swagger-ui/index.html. Reserve /api/v1 for DTOs. Use @Valid on request bodies and Jakarta constraints on fields. ApiErrors uses Spring ProblemDetail for MVC exceptions. Use 400 for invalid input and 403 for forbidden access. Security filter denials may have empty bodies.
