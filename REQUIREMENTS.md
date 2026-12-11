
# Take-Home Task: Investment Application Approval Service

We prefer a smaller, well-reasoned solution over a large, unfinished one. Tell us in your README what you left out.

## AI usage

**Using AI tools is welcome and expected.** We do not grade on whether you used AI.
After you submit, you will have a technical **live session**. Be ready to explain any file, method, or test in your submission.

## Background

An **Investment Application (IA)** is a request for approval of an investment. Each IA has an amount, and the amount determines how many approvers must approve it:

| Amount | Approvers required |
|---|---|
| up to 1,000 | 1 |
| up to 2,000 | 2 |
| up to 3,000 | 3 |
| ... | one more approver for every started 1,000 |

In short: `required approvers = ceil(amount / 1000)`.

Each IA also has a **category** and a **cost center**. The cost center must belong to the selected category. The list of categories and cost centers come from the backend.

## What to build

A backend service that lets users create Investment Applications and lets approvers approve or reject them.

### Functional requirements

1. **Create an IA** with at least: title, description, amount and currency. The creator is the requester.
2. **Determine the required number of approvers** from the amount, using the rule above.
3. **Approve or reject an IA.** An approver records a decision, with an optional comment.
4. **IA status.** An IA is approved once it has the required number of approvals. A single rejection rejects the IA.
5. **Query IAs.** Get one IA with its decision history, and list IAs with filtering by status and paging.
6. **Notification event.** When an IA reaches a final status (approved or rejected), the service emits an event or message so another system can react (for example, to notify the requester). The delivery mechanism is your choice: RabbitMQ, Kafka, or an abstraction with an in-process implementation. Explain your choice.

### Security requirements

- Users must be authenticated. How you authenticate is up to you, and simple is fine (for example, basic auth with in-memory users, or JWT validation). Document your choice.
- Use Spring Security for authorization. At least two roles are needed: one for requesters and one for approvers.
- Access rules are partly up to you. Decide them, enforce them, and document them in your README.

### Technical requirements

- **Java and Spring Boot**, with **Spring Data JPA** and a **relational database** (PostgreSQL preferred, H2 acceptable). Include schema management (Flyway or Liquibase preferred).
- **REST API.** Document it (OpenAPI is welcome).
- **Automated tests** that check behaviour, not only coverage. We value a few meaningful tests over many trivial ones.
- **Dockerfile**, and a way to run the service locally (for example, `docker compose`).

### Frontend

An Angular (preferred) or React application that allow to submit IAs, lists them and lets an approver approve or reject a particular IA.

### Bonus

- Observability: structured logs, metrics, or health checks that you can justify.

## Open questions

The requirements above leave some things open on purpose. This is realistic: product owners rarely specify everything. For each open point you find:

- Make a reasonable decision and **write it down as an assumption** in your README, or
- Send us a question by email. We will answer within one working day.

You will not be penalized for either approach, but you will be asked to defend your decisions.

## What to submit

1. A Git repository. Please commit as you work rather than in one commit.
2. A **README** (replace this file or add `SOLUTION.md`) that covers:
   - How to build, run, and test the service.
   - **Design decisions and trade-offs.** What you chose, what you rejected, and why.
   - **Assumptions** you made for open points.
   - **Known limitations** and what you would do with more time.
   - **AI usage note.** Which tools you used, for which tasks, and what you changed or rejected in the generated output. A few honest sentences are enough.

## How we evaluate

We look at the following, roughly in this order of weight:

| Area | What we look for |
|---|---|
| Correctness | The approval rules work, including edge cases. |
| Design and reasoning | Clear structure, sensible trade-offs, documented assumptions. |
| Ownership | In the live session, you explain and change your own code with confidence. |
| Quality | Meaningful tests, readable and maintainable code. |
| Security | Authentication, authorization, input validation, safe defaults. |
| Delivery | Container setup |
| Communication | A README that helps a new team member get started. |

## Submission

Send your repository link to your recruiting contact by the agreed deadline. Good luck, and please contact us if anything is unclear.
