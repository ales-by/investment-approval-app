# Investment Approval App

A service where requesters submit investment applications (IAs) and approvers approve or reject them. The amount of an IA, converted to USD, sets how many approvers must approve it: one for every started 1,000 USD.

## Overview
---
```
Browser (React SPA) ──/api/*──▶ nginx (frontend container) ──▶ Spring Boot backend ──▶ PostgreSQL
                                                                     │
                                                                     └─▶ outbox relay ──▶ Kafka topic ia.finalized ──▶ (other systems)
```

- One deployable backend (modular monolith), one PostgreSQL, one single-node Kafka, one SPA, all in `compose.yaml`.
- nginx forwards `/api/*` unchanged, so every backend endpoint lives under `/api/v1/...`.

| Path | Stack |
|---|---|
| `backend/` | Java 21, Spring Boot 4.2, Maven, Spring Data JPA, Flyway, PostgreSQL, Spring Security (JWT), Spring Kafka |
| `frontend/` | React 19, TypeScript, Vite (served by nginx in Docker) |

## Requirements assumptions
---
Here is a list of assumptions I made for unclear requirements. 

- **Use of the reference currency for IA approvals calculation** Each IA has a currency, and the rule says 1 approval per started 1000 without naming a currency. My assumption is that the number of approvals should be calculated against some reference currency (I choose USD) and application amounts should be converted to the currency for that purpose. In the current implementation, conversion rates are stored in the database. The rate is copied onto the IA when it is created, so a later rate change does not move an IA that is in flight. The approver count is computed on the exact converted amount, because rounding to cents first can lower the count. In a production-grade system I expect to use some third-party api with a cache for that. `CurrencyConverter` service encapsulates conversion logic, so a change of approach could be done smoothly. 

- **Supported currencies** List of supported currencies was not provided, so I picked USD, EUR, GBP, and MNT

- **Max limits on IA amount** Rule that we need 1 approver for 1000 (ceil) USD has one interesting edge case: what if requester requests IA with amount > n*1000, where n - number of approvers in the system? There is a limit in the current implementation on the max amount of IA = n * 1000. However, system doesn't handle cases when application was created based on number of approvers that decreased later. In that case, the application will stay in the system waiting for approval till a new approver is added to the system and approves it. From my perspective handling such a case is out of scope for this task.

- **Each user has exactly one role** Looks logical that requester and approver roles should be separated to avoid self-approving

- **Decisions are final** The system doesn't support editing, cancellation or removal of submitted applications. All approve/reject decisions are final and cannot be changed later. In my opinion, it is better to start with these straightforward guardrails and make them more flexible if needed in the future.

- **Processing of identical IA** It is not clear from the requirements how identical applications should be processed. I assume that there could be a place for such business logic (for example, recurring applications), however system should handle cases of application double send. So, the backend allows identical applications, but the application form uses `Idempotency-Key` header on create.

- **Categories, cost centers info source** Requirements mention that these data "come from backend". It is not clear whether this service was meant, or some outside system. For simplicity, I put categories and cost centers as read-only seeded data in the database.

## HOWTO run
---
Prerequisites: Docker with Docker Compose. To run the apps outside Docker you also need JDK 21 and Node.js 22 or later. You don't need Maven: the backend ships with the Maven wrapper (`./mvnw`).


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

### Users
Every seed user has the password `password`.

| User | Role |
|---|---|
| `alice`, `frank` | `REQUESTER` |
| `bob`, `carol`, `dave`, `erin`, `grace` | `APPROVER` |

### Develop with hot reload
Run PostgreSQL and Kafka in Docker and the apps on your machine:

```bash
make db          # PostgreSQL on localhost:5432, Kafka on localhost:9092
make install     # once
make backend     # terminal 1: http://localhost:8080
make frontend    # terminal 2: http://localhost:5173 (proxies /api to :8080)
```

The backend reads `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `KAFKA_BOOTSTRAP_SERVERS`, and `JWT_SECRET`. It refuses to start without a `JWT_SECRET` of at least 32 bytes. `make backend` reads it from `.env`.

### Database migrations
Flyway owns the schema. To change it, add the next file to `backend/src/main/resources/db/migration` (`V5__description.sql`, then `V6__...`). Migrations run at startup. Hibernate only validates the entities against the schema (`ddl-auto=validate`).

## Use the API
---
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
| `GET /api/v1/applications?status=&page=&size=` | any user | Page of IA summaries, newest first. Requesters get only their own |
| `GET /api/v1/applications/awaiting-my-decision` | approver | Pending IAs that the caller has not decided yet, oldest first |
| `GET /api/v1/applications/{id}` | any user | One IA with its decision history. A requester gets `404` for someone else's IA |
| `POST /api/v1/applications/{id}/decisions` | approver | Records `APPROVE` or `REJECT` with an optional comment |

The OpenAPI document is at `/api/v1/openapi`. Every error, including `401` and `403`, uses the RFC 9457 problem format (`application/problem+json`). Unexpected errors return `500` with no internal details.

## Access rules
---
- Requesters create IAs and see only their own. Another requester's IA returns `404`, which does not reveal that it exists.
- Approvers see all IAs, decide on pending ones, and have their own queue of IAs awaiting their decision.
- `GET /api/health`, `/actuator/health`, the OpenAPI document, and Swagger UI are public. Every other endpoint needs a valid token.
- The service returns `400` for invalid input, `401` for a missing, invalid, or expired token, `403` for the wrong role, `404` for an unknown or hidden IA, and `409` for a decision that conflicts with the IA's state or an `Idempotency-Key` reused for different content.

## Testing
---
Run everything with `make test`. The backend tests need Docker, because Testcontainers starts PostgreSQL and Kafka for them.

| Level | What | Tooling | How to run |
|---|---|---|---|
| Unit | `ApprovalPolicy`: USD ceil boundaries, conversion before ceil, capacity limit. `InvestmentApplication.decide`: approvals reaching required, single reject, decision on final IA, duplicate approver, event emitted exactly once. `OutboxRelay`: a failed send leaves the event and those after it pending; the next run sends them in order | JUnit, Mockito, no Spring | `cd backend && ./mvnw test -Dtest='InvestmentApplicationTest,OutboxRelayTest'` |
| Web + security | Token endpoint (good and bad credentials, expired token), role matrix per endpoint (401/403/404), validation → 400 ProblemDetail, requester cannot see others' IAs | `@SpringBootTest` + MockMvc + Testcontainers PostgreSQL | `cd backend && ./mvnw test -Dtest='SecurityApiTest,ApplicationApiTest'` (needs Docker) |
| Integration | Create in EUR → N approvals → APPROVED → one record on `ia.finalized`; concurrent last approvals give one finalization. Kafka down → backlog grows, then drains: unit-tested against a mocked Kafka, checked by hand against the real broker in the Docker stack | Testcontainers PostgreSQL + Kafka | `cd backend && ./mvnw test -Dtest='NotificationEventTest,ApplicationApiTest'` (needs Docker); outage by hand: `make up`, `docker compose stop kafka`, decide an IA, `docker compose start kafka`, `make events` |
| Frontend | Pages rendered through the real routes with a faked API: login, limits, retries, decisions, conflicts. Lint and type-check | Vitest, Testing Library, oxlint, tsc | `cd frontend && npm run lint && npx tsc -b && npm test` (no Docker) |


## Design decisions and trade-offs
---
- **The IA owns its approval rules.** `InvestmentApplication.decide` is the only method that changes the status. It rejects decisions on a final IA and second decisions by the same approver. It returns the finalization event when the IA becomes final. The service only loads, calls, and saves.
- **Concurrent decisions are serialized with a row lock.** The decision path loads the IA with `SELECT … FOR UPDATE`. If two approvers give the last approval at the same moment, one gets `201` and the other gets `409`, and only one event is emitted. Optimistic locking was rejected because the client or the service would then need retry logic.
- **The event goes through a transactional outbox to Kafka.** The status change and an `outbox_event` row commit in one transaction. A scheduled relay sends unpublished rows to the `ia.finalized` topic and marks them published. Kafka cannot join a database transaction, so a direct send after commit could lose the event. Delivery is at least once. Each record carries an `eventId` header that consumers use to drop duplicates. The record key is the IA id, so the events of one IA stay in order. While Kafka is down, the API keeps working and events wait in the outbox. The `ia.outbox.backlog` gauge shows how many are waiting.
- **Kafka rather than RabbitMQ or an in-process event.** An in-process event cannot reach another system, and it is lost if the service stops before handling it. Kafka keeps the events in a log, so each consuming system reads them through its own consumer group, and a system added later can replay past events. The record key keeps the events of one IA in order. RabbitMQ would also work, and is simpler to operate for plain notifications; I chose Kafka for the retained log and replay.
- **The backend issues its own JWTs.** `POST /api/v1/auth/token` checks a BCrypt password and returns an HS256 token that expires after one hour. All other endpoints run Spring Security's OAuth2 resource server. An identity provider such as Keycloak was rejected as too heavy for this task. Moving to one later changes only the token issuer and `SecurityConfig`.
- **Users live in the database.** The service counts approvers to enforce the approval capacity, and `requested_by` and `approver` are foreign keys to `app_user`.
- **A retried create does not make a second IA.** The client sends a UUID in the `Idempotency-Key` header. Repeating the key with the same content returns the original IA; repeating it with different content returns `409`. Blocking IAs with matching content was rejected, because buying the same thing twice is legitimate. The header is optional, so a client that omits it gets no protection.
- **Only the cost center is stored on an IA.** The category comes through the cost center, so the two can never disagree.
- **React instead of Angular.** Angular is preferred in the task, but a React was mentioned as acceptable solution, so I choose it because I have more experience with it.

## Observability
---
- In Docker, the backend writes JSON logs in ECS format. Log lines on the create and decide paths carry `applicationId`.
- Micrometer metrics at `/actuator/metrics` (token needed): `ia.created`, `ia.decisions` by `type`, `ia.finalized` by `status`, and the `ia.outbox.backlog` gauge.
- `/actuator/health/liveness` and `/actuator/health/readiness` feed the compose health check. Readiness reports `503` while PostgreSQL is down. Kafka is left out on purpose, because the API keeps working without it.


## Known limitations and what I would do next
---
- No automated browser tests. The frontend tests fake the API, so they do not catch a change in the real one.
- If the token expires while a form is open, the user returns to login and loses the input. After login, the user always lands on the home page.
- The new application form needs HTTPS or `localhost`, because browsers offer `crypto.randomUUID` only there.
- The approval capacity is checked only when an IA is created. If approvers were removed later, a pending IA that needs more approvals than remain would stay pending.
- Exchange rates never change. A real system would load them from a rate provider.
- No refresh tokens. A user logs in again after an hour.
- The relay holds a database transaction while it waits for Kafka acknowledgements, for up to 10 seconds per event. That is fine at this volume. At higher volume, I would send without the lock and mark rows in a second short transaction.
- No rate limit on `POST /api/v1/auth/token`.
- The Kafka outage is tested only against a mocked Kafka. With a real broker it was checked by hand against the Docker stack: a decision returned `201`, the backlog went to 1, and the event arrived once after Kafka restarted.

## AI usage note
---
I used Claude Code (Claude Opus 5.5) with the pstack plugin as an implementation assistant. The architecture and every decision described in this README are mine.

My workflow: I designed each part and set its constraints, the AI drafted the code and tests to that design, and I reviewed every change, corrected it where it went wrong, and checked the running stack by hand before merging.

What I changed or rejected in its proposals: I added USD conversion and the approval capacity limit, split the requester and approver roles, chose Kafka with an outbox and backend-issued JWTs, and added the approver's "awaiting my decision" queue.
