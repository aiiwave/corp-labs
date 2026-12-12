# Car Rental — Midterm 2 (weeks 9–15)

Same product as Labs 1–6: **Car Rental**, main item **Rental Request** (`REQUESTED → APPROVED → RENTED`).
New in this project: **real users in PostgreSQL**, sign-up, and a page for every role.
Java 21, Spring Boot 3.4.5, PostgreSQL 16, Flyway, Spring Security + JWT (HS256, 15 minutes).

## Roles

| Role | Who | Can do |
| --- | --- | --- |
| `USER` | customer, created by **Create account** | file requests, see **only their own** |
| `MANAGER` | staff | file requests, see **all** requests, **approve** (the locked action), **make another person a manager and block accounts** |
| `ADMIN` | overseer | read-only: overview, all requests, all users |

Sign-up always creates a `USER`. A manager can make another person a `MANAGER` later (**Users & access** page).
A manager cannot change their own account, cannot touch an `ADMIN`, and cannot grant `ADMIN`.
Every role change is written to `role_grant` (who, whom, old role, new role, when).

## Run it

```
docker compose up -d          # PostgreSQL 16 on :5433 and pgAdmin on :5050
mvn -q verify                 # tests (they use the same PostgreSQL)
mvn spring-boot:run           # or run Application from IntelliJ; dev profile is the default
```

* App: <http://localhost:8080/> · Swagger: <http://localhost:8080/swagger-ui.html>
* Flyway creates the tables on the first start (`V1` to `V4`). The dev profile adds one demo account per role:

| username | password | role |
| --- | --- | --- |
| `user` | `user-dev` | USER |
| `manager` | `manager-dev` | MANAGER |
| `admin` | `admin-dev` | ADMIN |

Everything in the whole app in one container (db + app, dev profile): `docker compose --profile full up --build`.

Optional, the other team's service on port 9090 (JDK only): `java tools/MockDownstream.java 9090 ok|slow|down|reject`.

## Open the database in pgAdmin

**With docker compose (nothing to type but one password):**

1. <http://localhost:5050> → email `admin@example.com`, password `admin`.
2. Left tree: **Servers → Car Rental (css)**. pgAdmin asks for the database password: `css`.
3. **Databases → css → Schemas → public → Tables**: `app_user`, `rental_request`, `role_grant`, `flyway_schema_history`.
4. Right click `app_user` → **View/Edit Data → All Rows**. Or open **Tools → Query Tool** and paste `db/demo-queries.sql`.

**With desktop pgAdmin and the docker database:** **Register → Server**: host `localhost`, port `5433`, database `css`, user `css`, password `css`.
The container publishes PostgreSQL on **5433**, not 5432, because many PCs already run their own PostgreSQL on 5432 and the app would silently connect to that one.

**Without docker (your own PostgreSQL on 5432):** run `db/setup-local.sql` once as `postgres`, change `localhost:5433` to `localhost:5432` in `application-dev.yaml`, and register the server with port `5432`.

What to show the teacher: `app_user.password_hash` starts with `{bcrypt}` (no plain passwords), `role` and `status`
have `CHECK` constraints, `rental_request.customer_id` is a foreign key to `app_user`, `rental_request.business_key` is `UNIQUE`.

```
app_user (id PK, username UNIQUE, email UNIQUE, password_hash, full_name, phone, role, status, created_at)
   │  1                                   │  1
   │  many                                │  many
rental_request (id PK, business_key UNIQUE, status, title, customer_id FK, created_at)
role_grant     (id PK, user_id FK, granted_by FK, old_role, new_role, created_at)
```

## The pages (one page, the token only in memory)

* Not signed in: **Sign in / Create account**.
* `USER`: **New request**, **My requests** (status badges), **Profile**.
* `MANAGER`: **Requests** (button *Approve*), **Users & access** (role dropdown, *Block / Unblock*), **New request**, **Profile**.
* `ADMIN`: **Overview** (numbers and a status chart), **Requests**, **Users** (read only), **Profile**.
* The black bar at the bottom shows the last API call with `code`, `message`, `correlationId`.

The token is kept in a JavaScript variable only (never in the URL, never in browser storage), so a reload signs you out. That is deliberate.

## API (week 9: resources, verbs, status codes)

| Call | Who | Success | Errors |
| --- | --- | --- | --- |
| `POST /api/v1/auth/register` | anyone | 201 | 400 `VALIDATION`, 409 `DUPLICATE` |
| `POST /api/v1/auth/login` | anyone | 200 + token | 400, 401 |
| `GET /api/v1/users/me` | any role | 200 | 401 |
| `GET /api/v1/users` | MANAGER, ADMIN | 200 | 401, 403 |
| `PATCH /api/v1/users/{id}/role` `{"role":"MANAGER"}` | MANAGER | 200 | 400, 401, 403, 404 |
| `PATCH /api/v1/users/{id}/status` `{"status":"BLOCKED"}` | MANAGER | 200 | 400, 401, 403, 404 |
| `POST /api/v1/rental-requests` `{"title":"…","businessKey":"RR-1"}` (key optional) | USER, MANAGER | 201 + `Location` | 400, 401, 403, 409 `DUPLICATE` |
| `GET /api/v1/rental-requests` | all roles (USER: own only) | 200 | 401 |
| `GET /api/v1/rental-requests/{id}` | all roles (USER: own only) | 200 | 400, 401, 404 |
| `POST /api/v1/rental-requests/{id}/approve` | **MANAGER** | 200 | 401, 403, 404, 409 `INVALID_TRANSITION` |
| `GET /api/me` | all roles | 200 | 401 |
| `GET /actuator/health`, `/actuator/info` | anyone | 200 | — |
| `/actuator/env`, `heapdump`, `metrics`, `beans`, … | — | **404** (not exposed) | — |

All errors have the same body: `{"code", "message", "correlationId"}`. No stack trace, no class name.
One `X-Correlation-Id` per request (header, error body, outbound call, log line). Versioning: `/api/v1`; new fields are only added, never renamed.

## Security (week 10)

* **Authentication**: login reads the user from `app_user` (`AppUserDetailsService`), BCrypt checks the password, `TokenService` signs a JWT (`sub` = username, `roles` claim, 15 minutes).
  A `BLOCKED` account is disabled: login gives the same `401 bad username or password` as a wrong password.
* **Filter chain**: `CorrelationFilter` → Spring Security (`JwtDecoder` checks signature, expiry, issuer) → controller. Order of the rules: login/register, actuator, static page, springdoc, **approve**, **users**, rental requests, `/api/me`, `denyAll`.
* **401** = no or bad token. **403** = valid token, wrong role. A customer asking for somebody else's request gets **404**, not 403 (no leak that it exists).
* **Locked action**: `approve` needs `MANAGER` twice: in the chain and `@PreAuthorize` on the service. The actor is the token name, never a JSON field.
* Known trade-off: the role is inside the token, so a role change or a block is fully effective at the **next login** (a blocked person's old token lives at most 15 minutes).

## Architecture (week 11)

A **modular monolith**: one program, one database, packages with one-way dependencies.

```
handler (controllers, advice, filter)  →  config (services, security)  →  domain (rules, no Spring)
                                                 ↓
                                  persistence (JDBC, JPA)     client (RestClient)
```

`ArchitectureTest` greps the rules: domain has no Spring/JDBC/HTTP, no URL or secret literals in Java, one place mints the correlation id.
Could become a service later: **notifications** (already behind `NotificationPort`) and **users/access** (own table, own service class).

## Platform (week 12)

`application.yaml` (shared) + `application-dev.yaml` (localhost, demo users) + `application-prod.yaml` (everything from the environment).
`@ConfigurationProperties`: `JwtProperties`, `DownstreamProperties`. Actuator exposes only `health` and `info`; details are hidden.

| Prod variable | Meaning |
| --- | --- |
| `CSS_DB_URL`, `CSS_DB_USER`, `CSS_DB_PASSWORD` | PostgreSQL |
| `CSS_JWT_SECRET` | at least 32 characters |
| `CSS_ADMIN_PASSWORD` | creates the first `admin` when there is none (empty = no admin) |
| `CSS_DOWNSTREAM_URL` | notification service |

## Integration (week 13)

After `approve` commits, `POST /notifications` tells the customer. It is a **side effect**, not a required call:
timeout (2 s), connection refused, 429 or 5xx → `DownstreamUnavailable`, logged with the correlation id, **the row stays `APPROVED` and the manager gets 200**.
No retry: the POST is attempted once and a second approve is `409` before it can reach the client.
Signals: logs (`correlationId=…`) and in-process metrics; `/actuator/metrics` is closed.

## Delivery (week 14)

* `Dockerfile`: build stage (Maven + JDK 21), run stage (JRE, one jar, user `app`, no secret inside).
* `.github/workflows/midterm-2.yml`: **CI** `mvn verify` on every push against `postgres:16`; **CD** job `image` runs only after a green build on `main` and pushes `ghcr.io/<owner>/<repo>/car-rental-midterm-2`.
* Feature freeze: after this, bug fixes only.

## Week 15 — the five things to show

| Item | How to show it |
| --- | --- |
| **The running API** | Swagger → *Authorize* with a token → create, list, approve. Or the page as `user`, then as `manager`. |
| **Complete on a downstream timeout** | `java tools/MockDownstream.java 9090 slow`, approve as manager: answer `200`, status `APPROVED`, log line `notifier failed … stays APPROVED`. |
| **A duplicate business key** | Create `RR-1` twice as `manager`: second is `409 DUPLICATE`; `SELECT count(*) FROM rental_request WHERE business_key='RR-1'` is `1`. The `UNIQUE` constraint decides, not an `if`. |
| **One production failure** | Stop PostgreSQL (`docker compose stop db`): `/actuator/health` becomes `503`, API calls give `500 INTERNAL` with a `correlationId` and no stack trace; the stack trace is only in the log under that id. Start it again: health is `200`, no restart needed. |
| **One architecture trade-off** | Modular monolith instead of microservices: one deploy and one transaction (approve + row update is atomic) against no independent scaling. Or: role inside the JWT (no database hit per request) against role changes applying at the next login. |

## Tests

`mvn verify` (needs PostgreSQL on `localhost:5433`, `css`/`css`/`css`).

| Test | What it locks |
| --- | --- |
| `AccessPolicyTest`, `UserServiceTest` | who may change whose role, hash instead of password, duplicate user |
| `SecurityRulesTest` | one test per row of the rules above (401, 403, 200) |
| `AuthControllerTest`, `RentalControllerTest` | validation messages, 201, 409, 404, 500 without details |
| `AccessFlowIntegrationTest` | real database: sign-up, BCrypt in the table, own-requests-only, role grant stored, blocked login |
| `AuthIntegrationTest`, `RentalApiIntegrationTest`, `ActuatorTest` | login, bad tokens, approve flow, actuator closed |
| `ArchitectureTest`, `Rule*Test`, `RentalPolicyTest`, `*PersistenceTest` | carried over from Labs 2–6 |
