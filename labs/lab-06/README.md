# Car Rental — Lab 6: integrations, Docker, CI, freeze

Same product as Labs 1–5: **Car Rental**. Main item: **Rental Request** (`REQUESTED → APPROVED → RENTED`).
Roles: `AGENT` (junior) and `MANAGER` (senior). Locked action: `approve` (`REQUESTED → APPROVED`).
Business key: `RR-…`. Java 21, Spring Boot 3.4.5, PostgreSQL 16.

## Downstream

| | |
| --- | --- |
| URL path called | `POST {app.downstream.base-url}/notifications` with `{"rentalId": "<uuid>", "status": "APPROVED"}` |
| Kind of call | **side effect after commit** (tell the customer). It is **not** required for the status change. |
| Runs when | the `approve` transaction has committed, once per transition |
| On timeout, connection refused, 429 or 5xx | `DownstreamUnavailable` is caught. **The row stays `APPROVED`. The portal sees `200`.** |
| On another 4xx | `DownstreamRejected` is caught. Same result: row stays `APPROVED`, portal sees `200`. |
| Second approve | policy says `409 INVALID_TRANSITION` (`APPROVED → APPROVED`). The client is **not** called again. |
| Retry | none. The POST is attempted once. There is no read to retry. |

**A timeout completes the action, it does not fail it.** The customer notice is best effort: the money-relevant fact
(the request is approved) is already committed and must not be rolled back because a mail service was slow.
`503 DOWNSTREAM` and `422 DOWNSTREAM_REJECTED` are for a *required* call (e.g. a budget check before approve).
They are not this operation, so springdoc lists the success status `200` on `approve`, not 503/422.

| | Required call (not our product) | **Side effect after commit (Car Rental)** |
| --- | --- | --- |
| When | before the status change | **after the row has committed** |
| Timeout or 5xx | 503 DOWNSTREAM, row unchanged | **success status, row stays on the new status** |
| What is logged | correlationId and the domain error | **correlationId and that the notifier failed** |
| Second time | do not call again if status already moved | **do not call again if this transition already happened** |

How the code does it (`RentalStatusService.approve`): `TransactionTemplate` runs read → policy check → guarded
`UPDATE … WHERE id=? AND status='REQUESTED'`; it commits; only then `notifications.statusChanged(...)` runs inside a
`try/catch (DownstreamUnavailable | DownstreamRejected)`. The guarded UPDATE also closes the race of two managers
approving at the same moment: the loser gets 0 rows, throws `InvalidTransition`, and never reaches the client.

### Status mapping (`HttpNotificationClient.map`)

| Their answer | Domain exception | Second POST in this request |
| --- | --- | --- |
| 2xx in time | none | no |
| timeout, connection refused | `DownstreamUnavailable` | no |
| 429, 500, 503, 504 | `DownstreamUnavailable` | no |
| 400, 401, 404, 409 | `DownstreamRejected` | no |

Both exceptions extend `RuntimeException` and live in `domain` (no Spring, no `java.net.http`).
`RestClientResponseException` (status) and `ResourceAccessException` (timeout) stay inside `client`.

### RestClient

`HttpNotificationClient.restClient(builder, props)` builds the client from `DownstreamProperties` (`baseUrl` + `timeout`):
connect timeout **and** read timeout are that one `Duration`. `application-dev.yaml` says `timeout: 2s`.
The 200 ms value exists only in `HttpNotificationClientTest`, against a real socket. The `@Bean` receives Boot's
`RestClient.Builder`, so the call is timed by Micrometer. No `new RestClient()`, no URL literal in Java.

## One correlation id

`CorrelationFilter` (`@Order(HIGHEST_PRECEDENCE)`, before Spring Security) chooses **one** id per request:
the `X-Correlation-Id` header if it is clean (not blank, ≤ 64 characters, no whitespace), otherwise one generated UUID.

| Place | Value |
| --- | --- |
| request header (when clean) | that value |
| response header `X-Correlation-Id` | that value |
| body `correlationId` on 400, 401, 403, 404, 409, 500 | that value |
| outbound `POST /notifications` header | that value (RestClient interceptor reads MDC) |
| log line | `correlationId=<that value>` |

The advice, the authentication entry point and the access-denied handler only *read* it (`CorrelationFilter.current()`).
`missing` would mean the filter did not run. Nobody else calls `UUID.randomUUID()` for this
(`ArchitectureTest` greps for it).

Log pattern (`application.yaml`): `logging.pattern.level: "%5p correlationId=%X{correlationId:-}"`.
The notifier line carries ids and a status token only: **no title, no name, no token**:

```
WARN correlationId=car-4421 notifier failed, rental 0b7e…  stays APPROVED: downstream not reachable
```

Signals we ship: **logs** (above) and **metrics** in process (Micrometer times the `RestClient` call).
`GET /actuator/metrics` is **404**: only `health,info` are exposed.

## Rules table (Lab 5, unchanged except the actuator row)

| Action | AGENT (junior) | MANAGER (senior) | No token |
| --- | --- | --- | --- |
| `POST /api/v1/auth/login` | anyone | anyone | allowed |
| Create and read rental requests | yes | yes | 401 |
| `POST /api/v1/rental-requests/{id}/approve` (locked) | 403 | yes | 401 |
| `GET /api/me` | yes | yes | 401 |
| `GET /actuator/health`, `GET /actuator/info` | anyone | anyone | allowed |
| `GET /actuator/env`, `heapdump`, `metrics`, `beans` … | **404** (not exposed) | **404** | **404** |
| springdoc UI and `/v3/api-docs/**`, the auth page | anyone | anyone | allowed |
| Anything else | 403 | 403 | 401 |

Why 404 and not 401 for unexposed actuator URLs: only `health,info` are exposed in yaml, so every other `/actuator/*`
does not exist. `GET /actuator/**` goes through the chain (the Docker check in the lab expects `env` → 404), and a test
(`ActuatorTest`) locks 404 with and without a token. `POST /actuator/shutdown` still falls to `denyAll`.
Chain order: login, actuator, auth page, springdoc, locked verb `approve`, `/api/v1/**`, `/api/me`, `denyAll`.

## Errors

Every error body is `code`, `message`, `correlationId`. No stack trace, no class name.

| Case | Status | code |
| --- | --- | --- |
| blank field, title > 120, id not a UUID, body not JSON | 400 | `VALIDATION` |
| missing / bad / expired token, bad login | 401 | `UNAUTHENTICATED` |
| wrong role | 403 | `FORBIDDEN` |
| UUID not in the table | 404 | `NOT_FOUND` |
| business key already stored | 409 | `DUPLICATE` |
| policy forbids the move (approve twice) | 409 | `INVALID_TRANSITION` |
| wrong Content-Type | 415 | `UNSUPPORTED` |
| a bug nobody mapped | 500 | `INTERNAL` |

## Run it

PostgreSQL (classroom default `css` / `css` / `css` on `localhost:5432`):

```
docker compose up -d
```

Tests and the app on your machine (dev profile is the default):

```
mvn -q verify
mvn spring-boot:run
```

Open <http://localhost:8080/> (the auth page). Dev-only users: `agent` / `agent-dev`, `manager` / `manager-dev`.
Swagger: <http://localhost:8080/swagger-ui.html>.

Optional: play the other team's service on port 9090 (JDK only):

```
java tools/MockDownstream.java 9090 ok       # 204
java tools/MockDownstream.java 9090 slow     # sleeps 5 s, our 2 s timeout fires, approve is still 200
java tools/MockDownstream.java 9090 down     # 503, approve is still 200
```

Without it the app works too: the connection is refused, the notifier fails after commit, approve is `200`.

### Docker image (local only, nothing is uploaded)

PostgreSQL runs on the host with the classroom database. `localhost` inside the container is the container,
so the database and the downstream are reached as `host.docker.internal`. Build from the **repository root**:

```
docker build -t car-rental:local .
```

Windows `cmd`:

```
docker run --rm -p 8080:8080 ^
  -e SPRING_PROFILES_ACTIVE=prod ^
  -e CSS_DB_URL=jdbc:postgresql://host.docker.internal:5432/css ^
  -e CSS_DB_USER=css ^
  -e CSS_DB_PASSWORD=css ^
  -e CSS_JWT_SECRET=car-rental-classroom-dev-secret-0123456789 ^
  -e APP_DOWNSTREAM_BASEURL=http://host.docker.internal:9090 ^
  car-rental:local
```

Linux / macOS / Git Bash: the same command with `\` instead of `^` (on Linux add `--add-host=host.docker.internal:host-gateway`).

Check (both on localhost):

```
GET http://localhost:8080/actuator/health   ->  200 {"status":"UP"}
GET http://localhost:8080/actuator/env      ->  404
```

The image is a JRE and one jar, runs as user `app` (not root), and holds no password and no JWT secret.
`prod` ships no dev users, so you cannot log in there; for a full demo with the login page use
`docker compose --profile full up --build` (db + app on the dev profile).

### CI

`.github/workflows/ci.yml` runs `mvn -B -ntp verify` on every push and pull request against `postgres:16` with Temurin 21.
There is no deploy job.

Green Actions run: **<paste the URL of the green run here after the first push>**

## Packages

```
  dto          client                      handler                      config
  (vendor      HttpNotificationClient      controllers, records,        Application, services,
   JSON)       RestClient + DownstreamProperties   CorrelationFilter,    SecurityConfig, JwtConfig,
                                           ApiExceptionHandler,         NotificationConfig, RuleConfig
                                           ApiSecurityErrors
        \            |                  |                  /
         \           |                  |                 /
                          domain  (no Spring, no JDBC, no HTTP)
              RentalId  RentalStatus  RentalPolicy  Rule + TransitionRule + TerminalStatusRule
              NotificationPort  DuplicateRental  RentalNotFound  InvalidTransition
              DownstreamUnavailable  DownstreamRejected
                          persistence  (RentalJdbc, RentalJpa, RentalEntity)
```

Arrows point inward. `domain` never imports `org.springframework`, `java.sql`, `java.net.http` or `jakarta.*`
(`ArchitectureTest` greps it on every build).

## Tests (`mvn -q verify`, PostgreSQL must be running)

| Test | Locks |
| --- | --- |
| `HttpNotificationClientTest` | real socket on 127.0.0.1: 1 s sleep, 200 ms client → `DownstreamUnavailable`; 503 → unavailable, count 1; 400 → rejected, count 1; 429; refused; correlation header sent |
| `RentalStatusServiceTest` | side-effect column: row moves, new status returned, timeout and 400 keep it, second approve does not call the client |
| `CorrelationFilterTest` | echoed header, generated UUID, 65 chars replaced, space replaced, 401 and 403 use the filter's id |
| `SecurityRulesTest`, `AuthControllerTest`, `AuthIntegrationTest` | Lab 5: 401, 403, senior call, login, token checks |
| `RentalControllerTest`, `RentalApiIntegrationTest` | Lab 4 with a token: 201, 400, 404, 409; duplicate leaves one row |
| `RentalPersistenceTest`, `RentalStatusPersistenceTest` | Lab 3: rollback count 0, duplicate keeps count 1 |
| `ActuatorTest` | health 200 UP, info app name, env / heapdump / metrics 404 |
| `DownstreamPropertiesTest` | dev profile: `http://localhost:9090`, `2s` |
| `ArchitectureTest` | no Spring in domain, no URL literal or secret in `src/main/java`, no second id minted |

## Frozen

After local health is 200 and the Actions run is green, only bug fixes, a failing test, the README, the diagram and the
CHANGELOG change until the defense. No new endpoint, no new table, no third role.
