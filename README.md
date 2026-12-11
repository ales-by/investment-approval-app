# Investment Approval App

A service where requesters submit investment applications (IAs) and approvers approve or reject them. The amount of an IA, converted to USD, sets how many approvers must approve it: one for every started 1,000 USD.

| Path | Stack |
|---|---|
| `backend/` | Java 21, Spring Boot 4.2, Maven, Spring Data JPA, Flyway, PostgreSQL, Spring Security (JWT), Spring Kafka |
| `frontend/` | React 19, TypeScript, Vite (served by nginx in Docker) |

[ARCHITECTURE.md](ARCHITECTURE.md) holds the full design, with a decision log (D1 to D26). This README covers how to run the service and summarizes the decisions.

## Prerequisites

- Docker with Docker Compose
- To run the apps outside Docker: JDK 21 and Node.js 22 or later

You don't need Maven. The backend ships with the Maven wrapper (`./mvnw`).

## Run everything in Docker

```bash
make up          # docker compose up -d --build --wait
```

| Service | Address |
|---|---|
| Frontend | http://localhost:3000 |
| Backend | http://localhost:8080 |
| API docs (Swagger UI) | http://localhost:8080/api/swagger-ui.html |
| PostgreSQL | localhost:5432, database `investment_approval`, user and password `investment` |
| Kafka | localhost:9092, topic `ia.finalized` |

nginx in the frontend container forwards `/api/*` to the backend. Stop the stack with `make down`. Database data stays in the `postgres-data` volume, and `docker compose down -v` deletes it. The first `make` command creates `.env` from `.env.example`, with a random `JWT_SECRET`. To change ports, credentials, or the secret, edit `.env`. Compose refuses to start without `JWT_SECRET`, so a key published in this repository can never sign tokens.

To check a running stack end to end, run `scripts/smoke.sh`. It logs in, creates an IA, approves it to the required count, and finds the event on Kafka. To watch events arrive, run `make events`.

## Use the API

Every seed user has the password `password`.

| User | Role |
|---|---|
| `alice`, `frank` | `REQUESTER` |
| `bob`, `carol`, `dave`, `erin`, `grace` | `APPROVER` |

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/token -H 'Content-Type: application/json' \
	-d '{"username":"alice","password":"password"}' | jq -r .accessToken)

curl -s -X POST localhost:8080/api/v1/applications -H "Authorization: Bearer $TOKEN" \
	-H 'Content-Type: application/json' \
	-d '{"title":"Server rack","description":"Replacement","amount":2000,"currency":"EUR","categoryId":1,"costCenterId":11}'
```

| Method and path | Who | What |
|---|---|---|
| `POST /api/v1/auth/token` | anyone | Returns a JWT for a valid username and password |
| `GET /api/v1/me` | any user | The caller's username and role |
| `GET /api/v1/categories` | any user | Categories with their cost centers |
| `GET /api/v1/currencies` | any user | Supported currencies, USD rates, and the largest amount that can be approved in each |
| `POST /api/v1/applications` | requester | Creates an IA. Send a UUID in the `Idempotency-Key` header to make retries safe |
| `GET /api/v1/applications?status=&page=&size=` | any user | Page of IA summaries, newest first |
| `GET /api/v1/applications/awaiting-my-decision` | approver | Pending IAs that the caller has not decided yet, oldest first |
| `GET /api/v1/applications/{id}` | any user | One IA with its decision history |
| `POST /api/v1/applications/{id}/decisions` | approver | Records `APPROVE` or `REJECT` with an optional comment |

The OpenAPI document is at `/api/v1/openapi`. Every error, including `401` and `403`, uses the RFC 9457 problem format (`application/problem+json`). Unexpected errors return `500` with no internal details.

## Develop with hot reload

Run PostgreSQL and Kafka in Docker and the apps on your machine:

```bash
make db          # PostgreSQL on localhost:5432, Kafka on localhost:9092
make install     # once
make backend     # terminal 1: http://localhost:8080
make frontend    # terminal 2: http://localhost:5173 (proxies /api to :8080)
```

The backend reads `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `KAFKA_BOOTSTRAP_SERVERS`, and `JWT_SECRET`. The backend refuses to start without a `JWT_SECRET` of at least 32 bytes. `make backend` reads it from `.env`.

## Tests

```bash
make test        # backend tests, then frontend lint, type-check and tests
```

The backend tests need Docker, because Testcontainers starts PostgreSQL and Kafka for them.

- `InvestmentApplicationTest` checks the approval rules without Spring: the approver count at each 1,000 USD boundary, conversion before rounding, the approval capacity, single rejection, one decision per approver, and no decisions after a final status.
- `ApplicationApiTest`, `SecurityApiTest`, and `NotificationEventTest` drive the HTTP API with the real security config, database, and Kafka. They cover the role rules, token validation, input validation, visibility, the full approval and rejection flows, and the published event. They also cover the race where two approvers give the last approval at the same moment.

- The frontend tests render the pages through the real routes with a faked API. They cover login, the amount limit, safe retries, decisions, and conflicts. They need no Docker.

## Database migrations

Flyway owns the schema. To change it, add a file to `backend/src/main/resources/db/migration` named `V5__description.sql`, then `V6__...`. Migrations run at startup. Hibernate only validates the entities against the schema (`ddl-auto=validate`).

## Design decisions and trade-offs

- **The IA owns its approval rules.** `InvestmentApplication.decide` is the only method that changes the status. It rejects decisions on a final IA and second decisions by the same approver. It returns the finalization event when the IA becomes final. The service only loads, calls, and saves.
- **Concurrent decisions are serialized with a row lock.** The decision path loads the IA with `SELECT … FOR UPDATE`. If two approvers give the last approval at the same moment, one gets `201` and the other gets `409`, and only one event is emitted. Optimistic locking was rejected because the client or the service would then need retry logic.
- **The event goes through a transactional outbox to Kafka.** The status change and an `outbox_event` row commit in one transaction. A scheduled relay sends unpublished rows to the `ia.finalized` topic and marks them published. Kafka cannot join a database transaction, so a direct send after commit could lose the event. Delivery is at least once. Each record carries an `eventId` header that consumers use to drop duplicates. The record key is the IA id, so the events of one IA stay in order. While Kafka is down, the API keeps working and events wait in the outbox. The `ia.outbox.backlog` gauge shows how many are waiting.
- **The backend issues its own JWTs.** `POST /api/v1/auth/token` checks a BCrypt password and returns an HS256 token that expires after one hour. All other endpoints run Spring Security's OAuth2 resource server. An identity provider such as Keycloak was rejected as too heavy for this task. Moving to one later changes only the token issuer and `SecurityConfig`.
- **Users live in the database.** The service counts approvers to enforce the approval capacity, and `requested_by` and `approver` are foreign keys to `app_user`.
- **A retried create does not make a second IA.** The client sends a UUID in the `Idempotency-Key` header. Repeating the key with the same content returns the original IA; repeating it with different content returns `409`. Blocking IAs with matching content was rejected, because buying the same thing twice is legitimate. The header is optional, so a client that omits it gets no protection.
- **Only the cost center is stored on an IA.** The category comes through the cost center, so the two can never disagree.

## Assumptions

- **Amounts are converted to USD.** Thresholds are in USD. The rate is copied onto the IA when it is created, so a later rate change does not move an IA that is in flight. The approver count is computed on the exact converted amount, because rounding to cents first can lower the count.
- **Supported currencies are USD, EUR, GBP, and MNT.** The rates are illustrative seed data from 2026-12-01 and are never updated.
- **An IA cannot need more approvers than exist.** The backend rejects an IA whose USD amount is over 1,000 times the number of approvers. With five approvers the limit is 5,000 USD. The error names the limit in the entered currency, rounded down so that the limit itself is accepted.
- **Each user has exactly one role.** A requester cannot approve and an approver cannot request, so nobody can approve their own IA.
- **Decisions are final.** IAs cannot be edited or withdrawn, and decisions cannot be changed.
- **Categories, cost centers, exchange rates, and users are read-only seed data.**

## Access rules

- Requesters create IAs and see only their own. Another requester's IA returns `404`, which does not reveal that it exists.
- Approvers see all IAs, decide on pending ones, and have their own queue of IAs awaiting their decision.
- `GET /api/health`, `/actuator/health`, the OpenAPI document, and Swagger UI are public. Every other endpoint needs a valid token.
- The service returns `400` for invalid input, `401` for a missing, invalid, or expired token, `403` for the wrong role, `404` for an unknown or hidden IA, and `409` for a decision that conflicts with the IA's state or an `Idempotency-Key` reused for different content.

## Observability

- In Docker, the backend writes JSON logs in ECS format. Log lines on the create and decide paths carry `applicationId`.
- Micrometer metrics at `/actuator/metrics` (token needed): `ia.created`, `ia.decisions` by `type`, `ia.finalized` by `status`, and the `ia.outbox.backlog` gauge.
- `/actuator/health/liveness` and `/actuator/health/readiness` feed the compose health check. Readiness reports `503` while PostgreSQL is down. Kafka is left out on purpose, because the API keeps working without it.

## Known limitations and what I would do next

- No automated browser tests. The frontend tests fake the API, so they do not catch a change in the real one.
- If the token expires while a form is open, the user returns to login and loses the input. After login, the user always lands on the home page.
- The new application form needs HTTPS or `localhost`, because browsers offer `crypto.randomUUID` only there.
- The approval capacity is checked only when an IA is created. If approvers were removed later, a pending IA that needs more approvals than remain would stay pending.
- Exchange rates never change. A real system would load them from a rate provider.
- No refresh tokens. A user logs in again after an hour.
- The relay holds a database transaction while it waits for Kafka acknowledgements, for up to 10 seconds per event. That is fine at this volume. At higher volume, I would send without the lock and mark rows in a second short transaction.
- No rate limit on `POST /api/v1/auth/token`.
- No test for the relay while Kafka is down. That behavior was checked by hand against the Docker stack: a decision returned `201`, the backlog went to 1, and the event arrived once after Kafka restarted.

## AI usage note

<!-- TODO(author): review and rewrite in your own words before submitting. -->
Claude Code (Claude Opus 5.5) was used to draft `ARCHITECTURE.md` from the requirements. I answered its open questions and changed several of its proposals: USD conversion, the approval capacity limit, split roles, Kafka, JWT, and the approver queue. Claude Code then implemented the backend, the tests, and the Docker setup from that draft.
