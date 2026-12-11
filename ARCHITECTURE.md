# Architecture

Status: implemented in `backend/` and `frontend/`. Settled choices are in the [Decision log](#decision-log).

## Context

```
Browser (React SPA) ──/api/*──▶ nginx (frontend container) ──▶ Spring Boot backend ──▶ PostgreSQL
                                                                     │
                                                                     └─▶ outbox relay ──▶ Kafka topic ia.finalized ──▶ (other systems)
```

- One deployable backend (modular monolith), one PostgreSQL, one single-node Kafka, one SPA, all in `compose.yaml`.
- nginx forwards `/api/*` unchanged, so every backend endpoint lives under `/api/v1/...`.

## Entities

| Entity | Meaning | Persistence |
|---|---|---|
| **User** | Has exactly one role: `REQUESTER` or `APPROVER`. Read-only seed data. | `app_user` |
| **Requester** | User with role `REQUESTER`. Creates IAs. | (a `User`) |
| **Approver** | User with role `APPROVER`. Approves or rejects IAs. | (a `User`) |
| **InvestmentApplication** (IA) | Aggregate root: owns its decisions and its status. | `investment_application` |
| **Decision** | One approver's `APPROVE` or `REJECT` on an IA, with optional comment. Final. | `decision` |
| **Category** / **CostCenter** | Read-only reference data. A cost center belongs to exactly one category. | `category`, `cost_center` |
| **ExchangeRate** | USD value of one unit of a supported currency. Read-only reference data. | `exchange_rate` |
| **OutboxEvent** | Finalization event waiting to be sent to Kafka. | `outbox_event` |

## Domain rules

1. **Conversion to USD.** The amount is entered in any supported currency. Approval rules use `amountUsd = amount × usdRate`. The rate is copied onto the IA at creation (snapshot), so later rate changes never move an in-flight IA.
2. **Required approvers.** `requiredApprovals = ceil(amountUsd / 1000)`, computed once at creation and stored.
   - Computed on the exact product `amount × usdRate`, never on a rounded USD figure or a `double`. Rounding first would push, e.g., 999.996 USD to 1000.00 and still give 1, but 1000.004 would round to 1000.00 and wrongly give 1 instead of 2.
   - `amount > 0`, with no more decimals than the currency allows (`Currency.getDefaultFractionDigits()`).
   - USD edge cases: `0.01 → 1`, `1000.00 → 1`, `1000.01 → 2`, `3000.00 → 3`.
3. **Approval capacity.** An IA is rejected at creation if `requiredApprovals > number of approvers`, i.e. `amountUsd > approvers × 1000`. Every accepted IA can therefore actually be approved. With 5 seeded approvers the cap is 5,000 USD.
   - The 400 error states the maximum in the entered currency (e.g. "maximum is 4,612.50 EUR").
   - The form enforces the same limit before submitting (see Frontend). The backend stays the authority.
   - Capacity is checked only at creation. If the number of approvers ever drops below what a pending IA needs, that IA stays `PENDING` as is (known limitation; users are read-only seed data today, so it cannot happen yet).
4. **Status machine.** Final states are terminal; no further decisions are accepted.

   ```mermaid
   stateDiagram-v2
     [*] --> PENDING : create
     PENDING --> PENDING : APPROVE (approvals < required)
     PENDING --> APPROVED : APPROVE (approvals == required)
     PENDING --> REJECTED : REJECT (any one)
     APPROVED --> [*]
     REJECTED --> [*]
   ```
5. **One decision per approver per IA**, enforced in the aggregate and by a DB unique constraint. Decisions are final: no edit, no withdrawal. IAs cannot be edited or withdrawn either.
6. **Roles are disjoint.** `app_user.role` is a single column, so a requester can never approve and an approver can never request. This also makes self-approval impossible by construction.
7. **Cost center belongs to the category.** Only `cost_center_id` is stored; the category is derived through it, so the pair can never disagree in the database.
8. **One event per finalization.** Reaching `APPROVED` or `REJECTED` emits exactly one `ApplicationFinalized` event.

## Design: who owns what

Two shapes were sketched.

**A. Service-centric (rejected).** `InvestmentApplication` is a plain JPA row; `ApplicationService` counts decisions with a repository query and sets the status. The rules end up split across the service, queries and DB constraints, and any second write path would duplicate them.

**B. Aggregate-centric (chosen).** `InvestmentApplication` owns `decisions` and `status`. The only way to change status is:

```java
// returns the event when this decision finalized the IA, else empty
Optional<ApplicationFinalized> decide(String approver, DecisionType type, String comment, Instant now)
```

It enforces rules 4, 5 and 8 in one place and is unit-testable without Spring. Creation goes through one factory that applies rules 1 to 3. The service passes it a cost center that `CatalogService.costCenterInCategory` has already checked against the category (rule 7):

```java
InvestmentApplication.submit(String title, String description, UsdQuote quote, CostCenter costCenter, String requester, UUID idempotencyKey, int approverCount, Instant now)
```

`UsdQuote` (rate + exact USD amount) comes from the `fx` module and `approverCount` from the `identity` module, so the aggregate depends on neither. The service only orchestrates: fetch quote and approver count → `submit`/`decide` → append event to outbox → commit. Controllers contain no rules.

### Concurrency

Two approvers giving the last approval at the same moment must not both finalize. The decision path loads the IA with `@Lock(PESSIMISTIC_WRITE)` (`SELECT … FOR UPDATE`), so decisions on one IA are serialized. Transactions are short, so contention is negligible. The unique constraint `(application_id, approver)` backs up rule 5.

### Repeated submissions

A double-click or a retry after a timeout must not create a second IA. The client generates one UUID per submission and sends it as `Idempotency-Key` on `POST /applications`.

- Same requester, same key, same content: `201` with the original IA in its current state. Nothing is created.
- Same requester, same key, different content: `409`.
- Different key, or no key: a new IA, so two intentional identical purchases stay possible. The header is optional; a client that omits it gets no protection.
- A request that fails (e.g. 400) does not use up its key.

The unique constraint `(requested_by, idempotency_key)` settles simultaneous requests: the loser's insert fails, and the service returns the winner's IA from a new transaction.

## Backend modules

Package by feature under `com.investmentapproval`. Arrows are the only allowed dependencies.

```
investment ──▶ fx            (UsdQuote quote(BigDecimal amount, String currency))
investment ──▶ identity      (int countApprovers())
investment ──▶ catalog       (CostCenter costCenterInCategory(categoryId, costCenterId))
investment ──▶ notification  (OutboxWriter.append(eventId, type, aggregateId, payload))
all        ──▶ common        (NotFoundException, ConflictException, InvalidRequestException)
```

| Package | Contents |
|---|---|
| `investment` | `InvestmentApplication`, `Decision`, `DecisionType`, `ApplicationStatus`, `ApprovalPolicy` (ceil and capacity rules), `ApplicationFinalized`, `ApplicationRepository`, `ApplicationService`, `ApplicationController` (also serves `/currencies`, which needs the approver count), request and response records |
| `fx` | `ExchangeRate`, `ExchangeRateRepository`, `CurrencyRate`, `UsdQuote`, `CurrencyConverter` |
| `identity` | `AppUser`, `Role`, `CurrentUser`, `UserRepository`, `TokenService` (issues JWT), `AuthController` (`/auth/token`, `/me`), `SecurityConfig`, `JwtProperties`, `ApproverDirectory` |
| `catalog` | `Category`, `CostCenter`, repositories, `CatalogService`, `CatalogController` |
| `notification` | `OutboxEvent`, `OutboxRepository`, `OutboxWriter`, `OutboxRelay` (sends to Kafka), `NotificationConfig` (topic) |
| `common` | Exceptions that the domain throws and `web` maps to HTTP statuses |
| `web` | `ApiExceptionHandler` mapping exceptions to `ProblemDetail` (RFC 9457), `WebConfig` (`Clock`, OpenAPI), existing `HealthController` |

Entities never leave the service layer; controllers return DTO records.

## API

All under `/api/v1`, JSON, errors as `application/problem+json`, including the 401 and 403 that the security filters write. Documented with springdoc-openapi (`/api/v1/openapi`, Swagger UI in dev, with a Bearer auth scheme).

| Method & path | Roles | Result |
|---|---|---|
| `POST /auth/token` | public | `{accessToken, tokenType: "Bearer", expiresIn}` for valid `{username, password}` |
| `GET /me` | any authenticated | `{username, role}` |
| `GET /categories` | any authenticated | categories with nested cost centers |
| `GET /currencies` | any authenticated | `[{code, usdRate, maxAmount}]`; `maxAmount` is the approval capacity in that currency, `floor(approvers × 1000 / usdRate)` to the currency's decimals. Rounding down guarantees that any amount the form accepts, the backend accepts too |
| `POST /applications` | REQUESTER | `201` + `Location`, body = IA detail |
| `GET /applications?status=&page=&size=` | REQUESTER (own only), APPROVER (all) | page of IA summaries, newest first |
| `GET /applications/awaiting-my-decision?page=&size=` | APPROVER | page of `PENDING` IAs this approver has not decided yet, oldest first |
| `GET /applications/{id}` | REQUESTER (own), APPROVER | IA detail with decision history |
| `POST /applications/{id}/decisions` | APPROVER | `201`, body = updated IA detail |

**Create request:** `title` (1–200), `description` (≤ 4000), `amount` (> 0, currency's decimals), `currency` (must exist in `exchange_rate`), `categoryId`, `costCenterId`. The requester comes from the token, never from the body. Optional header `Idempotency-Key` (UUID), see [Repeated submissions](#repeated-submissions).

**Decision request:** `type` (`APPROVE` | `REJECT`), `comment` (optional, ≤ 1000).

**Summary:** `id, title, amount, currency, amountUsd, status, approvals, requiredApprovals, requestedBy, createdAt`. **Detail** adds `description, category, costCenter, usdRate, decisions[], finalizedAt`.

**Page envelope:** `{ items, page, size, totalElements, totalPages }`; `size` capped at 100 and `page` at 1,000,000, so the offset never overflows.

**Error mapping:**

| Situation | Status |
|---|---|
| Bean validation failure, cost center not in category, unknown category/cost center, unsupported currency, amount over approval capacity | 400 |
| Missing, invalid or expired token; wrong username or password | 401 |
| Wrong role | 403 |
| IA missing, or a requester reading someone else's IA | 404 (does not reveal that it exists) |
| Approver already decided this IA, IA already final, `Idempotency-Key` reused for different content | 409 |

## Security

- **Authentication: JWT issued by the backend.** `POST /auth/token` checks the password (BCrypt) against `app_user` and returns an HS256-signed JWT with `sub`, `role`, `iss`, `iat` and `exp` (1 hour). All other endpoints run Spring Security's OAuth2 resource server (`oauth2ResourceServer().jwt()`), which validates signature, issuer and expiry; a `JwtAuthenticationConverter` maps `role` to `ROLE_<role>`.
- The signing secret comes from `JWT_SECRET`. Startup fails if it is missing or shorter than 32 bytes. Compose refuses to start without it, and `make` creates `.env` with a random secret, so no known key ever signs tokens. No refresh tokens: the user logs in again after an hour.
- Rejected: Keycloak or another IdP in compose. It is the production answer, but it adds a heavy container and realm config, and counting approvers (rule 3) would need its admin API. Because the backend is already a standard resource server, moving to an external IdP changes only the token issuer and `SecurityConfig`.
- Stateless (`SessionCreationPolicy.STATELESS`). CSRF is disabled because the token travels in the `Authorization` header, not a cookie.
- **Seed users** (password documented in README): requesters `alice`, `frank`; approvers `bob`, `carol`, `dave`, `erin`, `grace`.
- **Authorization:** role rules per URL in `SecurityConfig`. Data-dependent rules are enforced in queries: requesters' list and detail queries include `requested_by = :user`. Approvers see all IAs.
- `/actuator/health` is public; other actuator endpoints need authentication.

## Notification event

`ApplicationFinalized { eventId, applicationId, status, requestedBy, amount, currency, amountUsd, finalizedAt }`, JSON.

Delivery: **transactional outbox → Kafka**.

1. The service writes an `outbox_event` row in the same transaction as the status change. An event exists if and only if the status change committed. Kafka cannot join the DB transaction, which is why the outbox exists.
2. `OutboxRelay` (`@Scheduled`, every 1 s) selects unpublished rows with `FOR UPDATE SKIP LOCKED`, sends each to topic `ia.finalized` (key = `applicationId`, header `eventId`), waits for the broker ack, and sets `published_at`.
3. Producer settings: `acks=all`, idempotence on. The topic is created at startup by a `NewTopic` bean.

Delivery is at-least-once; consumers deduplicate by `eventId`. Keying by `applicationId` keeps events of one IA in order. If Kafka is down, the API keeps working, events wait in the outbox, and the backlog gauge shows it. Kafka is therefore deliberately *not* part of readiness.

**Compose:** one `apache/kafka` node in KRaft mode (no ZooKeeper), with an internal listener for the backend and a `localhost:9092` listener for host-run development. `make events` tails the topic with the console consumer, to show events in the demo.

## Database (Flyway)

```
V2__schema.sql
app_user        (username varchar(100) PK, password_hash varchar(100) NOT NULL,
                 role varchar(20) NOT NULL CHECK (role IN ('REQUESTER','APPROVER')))
category        (id bigint PK, code varchar(50) UNIQUE, name varchar(200))
cost_center     (id bigint PK, code varchar(50) UNIQUE, name varchar(200), category_id FK → category)
exchange_rate   (currency char(3) PK, usd_rate numeric(20,10) NOT NULL CHECK (usd_rate > 0), as_of date NOT NULL)
investment_application (
  id uuid PK,                                   -- UUIDv7, generated by the app
  title varchar(200) NOT NULL,
  description varchar(4000) NOT NULL,
  amount numeric(19,2) NOT NULL CHECK (amount > 0),
  currency char(3) NOT NULL FK → exchange_rate,
  usd_rate numeric(20,10) NOT NULL,             -- snapshot at creation
  cost_center_id bigint NOT NULL FK → cost_center,
  requested_by varchar(100) NOT NULL FK → app_user,
  required_approvals int NOT NULL CHECK (required_approvals >= 1),
  status varchar(20) NOT NULL CHECK (status IN ('PENDING','APPROVED','REJECTED')),
  created_at timestamptz NOT NULL,
  finalized_at timestamptz NULL
)
  INDEX (status, created_at DESC), INDEX (requested_by, created_at DESC)
decision (
  id uuid PK, application_id uuid NOT NULL FK → investment_application,
  approver varchar(100) NOT NULL FK → app_user,
  type varchar(10) NOT NULL CHECK (type IN ('APPROVE','REJECT')),
  comment varchar(1000), created_at timestamptz NOT NULL,
  UNIQUE (application_id, approver)             -- also serves the awaiting-my-decision NOT EXISTS lookup
)
outbox_event (id uuid PK, type varchar(100) NOT NULL, aggregate_id uuid NOT NULL, payload jsonb NOT NULL,
              created_at timestamptz NOT NULL, published_at timestamptz NULL)
  INDEX (created_at) WHERE published_at IS NULL

V3__seed_reference_data.sql   categories, cost centers, exchange rates (USD, EUR, GBP, MNT), users

V4__idempotency_key.sql
investment_application + idempotency_key uuid NULL, UNIQUE (requested_by, idempotency_key)
```

Rates have 10 decimal places because 1 MNT is a fraction of a cent (about 0.0003 USD); 8 decimals would leave only 4 significant digits. Rates are seeded once and never updated.

`amountUsd` is not stored: it is `amount × usd_rate`, so it is computed on read and can never disagree with the stored amount and rate.

## Frontend (React)

Route-centric: each route's loader fetches what its page shows, and its action handles the form. There is no client cache and no global store.

| State | Owner |
|---|---|
| Token | `api/client.ts`, the only module that calls `fetch`; kept in `sessionStorage` |
| Current user and role | the layout route's loader (`/me`) |
| Status filter and page number | the URL |
| Applications | the current route's loader |
| Form fields and `Idempotency-Key` | the form |

After an action, React Router reloads the page's data, so an approval or a 409 shows the current state. Any other failed action returns an error status, which skips that reload: if the server is down, the reload would fail too, and the error page would replace the form and lose its input and key.

- Pages: Login; Applications list (status filter, paging); "Awaiting my decision" (approvers' default page); New application (category → cost center cascade, currency picker with the max amount from `/currencies`); Application detail (decision history; Approve/Reject with comment for approvers).
- `react-router` for routing. A small `api/client.ts` fetch wrapper adds `Authorization: Bearer …`, parses `ProblemDetail` errors, and returns to login on 401.
- The New application form validates `amount` against the selected currency's `maxAmount` from `/currencies`, shows the limit next to the field, and re-validates when the currency changes. It also checks the currency's decimals and `amount > 0`. Server errors are still shown, in case the limit changed.
- The New application form generates one UUID when it opens and sends it as `Idempotency-Key`, including on retries. It generates a new one after a success or when the user changes a field.
- The token is kept in `sessionStorage` so a page reload doesn't log the user out; it is cleared on logout and when the tab closes.
- The UI follows the role from `/me`, but the backend is the authority. Hidden buttons are convenience, not security.

## Observability

- Structured JSON console logs (`logging.structured.format.console=ecs`), with `applicationId` in the log context on the create and decision paths.
- Micrometer counters `ia.created`, `ia.decisions{type}`, `ia.finalized{status}`, and a gauge `ia.outbox.backlog` (unpublished events: the one metric that shows a stuck relay or an unreachable Kafka).
- Actuator liveness/readiness (used by the compose healthcheck). Readiness includes the DB (`management.endpoint.health.group.readiness.include=readinessState,db`) and leaves Kafka out.

## Testing

| Level | What | Tooling |
|---|---|---|
| Unit | `ApprovalPolicy`: USD ceil boundaries, conversion before ceil, capacity limit. `InvestmentApplication.decide`: approvals reaching required, single reject, decision on final IA, duplicate approver, event emitted exactly once | JUnit, no Spring |
| Web + security | Token endpoint (good and bad credentials, expired token), role matrix per endpoint (401/403/404), validation → 400 ProblemDetail, requester cannot see others' IAs | `@SpringBootTest` + MockMvc + Testcontainers PostgreSQL |
| Integration | Create in EUR → N approvals → APPROVED → one record on `ia.finalized`; concurrent last approvals give one finalization. Kafka down → backlog grows, then drains: checked by hand against the Docker stack, no automated test | Testcontainers PostgreSQL + Kafka |
| Frontend | Pages rendered through the real routes with a faked API: login, limits, retries, decisions, conflicts. Lint and type-check | Vitest, Testing Library, oxlint, tsc |

## Out of scope (for README "left out")

Editing or withdrawing IAs; changing decisions; approver assignment or delegation; updating exchange rates (seeded once); handling pending IAs when the approver count drops; admin APIs for users, categories, cost centers and rates; refresh tokens; an IdP; Kafka consumers inside this app; frontend E2E tests.

## Decision log

| # | Decision | Alternatives rejected | Why |
|---|---|---|---|
| D1 | Aggregate `InvestmentApplication` owns status and decisions; one `decide` method | Service counts decisions and sets status | Rules live in one place, unit-testable without Spring |
| D2 | Pessimistic row lock on the decision path | `@Version` optimistic locking | No retry logic for client or service; contention is negligible |
| D3 | Approval thresholds in USD; amount converted with a rate from `exchange_rate`, rate snapshotted on the IA | Nominal amount in its own currency | Same approval effort for the same real value; snapshot keeps in-flight IAs stable |
| D4 | Required approvers computed on the exact `amount × rate`, rounding only for display | Round to cents first | Rounding before `ceil` can lower the required count |
| D5 | Reject IAs whose `amountUsd > approvers × 1000` at creation | Accept and leave stuck; cap required approvals | Every accepted IA can actually be approved. Pending IAs are not revisited if approvers are removed later |
| D6 | Each user has exactly one role (single column) | Multiple roles plus a self-approval check | Self-approval impossible by construction; one fewer rule |
| D7 | Decisions and IAs are immutable once written | Edit, withdraw, change decision | Matches the requirements; keeps the status machine one-directional |
| D8 | Requesters see only their own IAs (404 for others); approvers see all | Everyone sees all | Least privilege; 404 doesn't reveal existence |
| D9 | Naming follows the requirements: Requester, Approver, Decision | Applicant, Resolution | One vocabulary across requirements, code and README |
| D10 | List returns summaries; decision history only on the detail endpoint | Full history in list | Avoids loading every decision of every row |
| D11 | `page`/`size` paging + `status` filter | `from`/`to` | Required filter; standard Spring Data `Pageable` |
| D12 | `GET /applications/awaiting-my-decision` for approvers | Client-side filtering | Paging stays correct; one query with `NOT EXISTS` |
| D13 | JWT issued by the backend (HS256), validated by Spring's resource server | HTTP Basic; Keycloak in compose | Your preference for JWT; no heavy IdP; switching to an external IdP later touches only the issuer |
| D14 | Users stored in the DB (seeded, read-only) | In-memory users | Needed to count approvers (D5) and for FKs on `requested_by` / `approver` |
| D15 | Transactional outbox → Kafka (single KRaft node) | Direct send after commit; RabbitMQ; in-process only | Kafka cannot join the DB transaction; outbox gives at-least-once without losing events |
| D16 | Kafka excluded from readiness | Fail readiness when Kafka is down | API keeps working; events wait in the outbox |
| D17 | Categories, cost centers and exchange rates are read-only Flyway seed data | Admin API | Not required; keeps scope small |
| D18 | Store only `cost_center_id`; category derived | Store both and validate | The pair can never disagree |
| D19 | React frontend (existing scaffold), token in `sessionStorage` | Angular; token in memory only | Scaffold exists; survives reload. Accepted risk: readable by XSS |
| D20 | Errors as RFC 9457 `ProblemDetail` | Custom error body | Built into Spring; one format for the frontend to parse |
| D21 | Exchange rates seeded once, never updated | Admin endpoint; periodic fetch from a rate API | Not needed for the task; the snapshot on the IA keeps results reproducible |
| D22 | Supported currencies: USD, EUR, GBP, MNT; rates stored with 10 decimals | 8 decimals | MNT's rate is tiny; 10 decimals keep conversion precise |
| D23 | Approval capacity enforced in the form and in the backend; error names the max in the entered currency | Backend only | Fast feedback for the user; backend remains the authority |
| D24 | Form limit is the capacity rounded down in that currency | Rounded to nearest | The form can never accept an amount the backend rejects |
| D25 | Optional `Idempotency-Key` header on create, unique per requester | Reject matching content with 409; allow duplicates | Stops double-clicks and retries from creating a second IA, without blocking intentional repeat purchases |
| D26 | Route-centric frontend: `react-router` loaders and actions | TanStack Query with an auth context | Five screens of load, show, submit; each piece of state has one owner and there is no cache to invalidate |

## Open questions

None at the moment.
