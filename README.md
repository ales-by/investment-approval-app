# Investment Approval App

Monorepo containing:

| Path        | Stack                                                  |
|-------------|--------------------------------------------------------|
| `backend/`  | Java 21, Spring Boot 4.2, Maven, JPA, Flyway, PostgreSQL |
| `frontend/` | React 19, TypeScript, Vite (served by nginx in Docker) |

## Prerequisites

- Docker with Docker Compose
- For running the apps outside Docker: JDK 21 and Node.js 22+

Maven doesn't need to be installed; the backend ships with the Maven wrapper (`./mvnw`).

## Run everything in Docker

```bash
make up          # docker compose up -d --build --wait
```

| Service    | URL                     |
|------------|-------------------------|
| Frontend   | http://localhost:3000   |
| Backend    | http://localhost:8080   |
| PostgreSQL | localhost:5432, database `investment_approval`, user/password `investment` |

nginx in the frontend container forwards `/api/*` to the backend. Stop with `make down`;
database data is kept in the `postgres-data` volume (`docker compose down -v` wipes it).
To change ports or credentials, copy `.env.example` to `.env` and edit it.

## Develop with hot reload

Run only PostgreSQL in Docker and the apps on your machine:

```bash
make db          # PostgreSQL on localhost:5432
make install     # once
make backend     # terminal 1: http://localhost:8080
make frontend    # terminal 2: http://localhost:5173 (proxies /api to :8080)
```

The backend's defaults in `application.properties` point at that local PostgreSQL;
they can be overridden with `DB_URL`, `DB_USERNAME` and `DB_PASSWORD`.

## Database migrations

The schema is managed by Flyway. Add SQL files to
`backend/src/main/resources/db/migration` named `V2__description.sql`, `V3__...`, and so on;
they run automatically at startup. Hibernate only validates entities against the schema
(`ddl-auto=validate`), it doesn't create tables.

## Tests

```bash
make test        # backend tests + frontend lint and type-check
```

Backend integration tests start a throwaway PostgreSQL container with Testcontainers,
so Docker must be running.

## Useful endpoints

- `GET /api/health`: sample API endpoint used by the frontend
- `GET /actuator/health`: Spring Boot Actuator health
