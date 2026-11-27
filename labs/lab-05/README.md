# Lab 5: Spring Security and the auth page

Same product: Car Rental. Main item: Rental Request.
Roles: `AGENT` (junior) and `MANAGER` (senior). Locked action: `approve` (REQUESTED to APPROVED).

## Rules table

| Action | AGENT (junior) | MANAGER (senior) | No token |
| --- | --- | --- | --- |
| `POST /api/v1/auth/login` | anyone | anyone | allowed |
| Create and read rental requests | yes | yes | 401 |
| `POST /api/v1/rental-requests/{id}/approve` (locked) | 403 | yes | 401 |
| `GET /api/me` | yes | yes | 401 |
| `GET /actuator/health` | anyone | anyone | allowed |
| springdoc UI and `/v3/api-docs/**` | anyone | anyone | allowed |
| Anything else (`/actuator/env`, `/actuator/info`, ...) | 403 | 403 | 401 |

The chain follows this table in order: login, health, auth page files, springdoc, the locked verb,
`/api/v1/**`, `/api/me`, then `denyAll`. The locked verb is above `/api/v1/**`.

## Login

`POST /api/v1/auth/login` with `{username, password}` returns
`{accessToken, tokenType: "Bearer", expiresIn: 900}`.

- Token: HS256, issuer `car-rental`, lifetime 15 minutes, claims `iss`, `sub`, `iat`, `exp`, `roles`.
- `roles` has the role names without `ROLE_` (`["MANAGER"]`). The resource server adds the prefix back.
- Wrong user and wrong password are the same 401: `UNAUTHENTICATED`, `bad username or password`.
- Blank username or password is 400 `VALIDATION`.

## Errors

Every error has `code`, `message`, `correlationId`.

| Case | Status | code | message |
| --- | --- | --- | --- |
| Missing, malformed, forged, expired token, wrong issuer | 401 | `UNAUTHENTICATED` | `valid token required` |
| Bad login | 401 | `UNAUTHENTICATED` | `bad username or password` |
| Wrong role | 403 | `FORBIDDEN` | `not allowed for your role` |
| Policy forbids the move (approve twice) | 409 | `INVALID_TRANSITION` | `Forbidden transition: ...` |

## Locked action

`POST /api/v1/rental-requests/{id}/approve`, the id is the UUID. Success is 200 with the new status.
The actor is `Authentication.getName()`. A body is not read, so a JSON `actor` or `role` is ignored.
The same role is checked twice: the URL rule and `@PreAuthorize("hasRole('MANAGER')")` on
`RentalStatusService.approve`. The agent never reaches the service.

## Secret and users

| Profile | Secret |
| --- | --- |
| `application.yaml` | none (only `app.jwt.issuer`) |
| `application-dev.yaml` | `app.jwt.secret`, classroom value, 32+ characters |
| `application-prod.yaml` | `app.jwt.secret: ${CSS_JWT_SECRET}`, no default |

A secret shorter than 32 characters stops the app at startup. There is no secret literal in `src/main/java`.
Dev users (profile `dev` only, in memory, BCrypt): `agent` / `agent-dev`, `manager` / `manager-dev`.
No user table, no Flyway V2.

## Auth page

`http://localhost:8080/` is `src/main/resources/static/` (`index.html`, `app.css`, `app.js`), served by the same process.
It keeps the token in a JS variable only. It shows the name and role from `/api/me`, creates and reads a rental request,
runs the locked `approve`, and logs out. After logout the next call is 401.

Marker's path: wrong password, log in as `agent`, create, approve (403, status still REQUESTED), log out,
log in as `manager`, approve (200, APPROVED), log out, read (401).

## Packages

- `domain`: `Rental`, ids, rules, exceptions (`InvalidTransition`). No Spring.
- `handler`: controllers (`RentalController`, `AuthController`, `MeController`), records, `ApiExceptionHandler`, `ApiSecurityErrors`.
- `persistence`: the entity and JDBC/JPA access.
- `config`: `Application`, services, `SecurityConfig`, `JwtConfig`, `JwtProperties`, `TokenService`, `DevUsersConfig`.
- `client`: `DownstreamProperties`, `LogNotificationClient`.

## Run

```
docker compose up -d
mvn -q verify
mvn spring-boot:run
```

Swagger: `/swagger-ui.html` (open, no token).
