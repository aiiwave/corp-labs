# lab-05: Spring Security, JWT login, locked approve, auth page

- [x] Same product as Labs 1-4. Roles AGENT and MANAGER, locked verb `approve`
- [x] README rules table: two roles, locked action, 401 vs 403
- [x] POST /api/v1/auth/login -> accessToken, Bearer, expiresIn 900
- [x] HS256, issuer car-rental, roles claim, 15 minutes. Bad login is one 401 message
- [x] Missing token is 401 UNAUTHENTICATED. Wrong role is 403 FORBIDDEN. Both are code, message, correlationId
- [x] Locked verb uses Authentication.getName(). AGENT does not call the service
- [x] @PreAuthorize matches the URL rule. Domain has no Spring import
- [x] Secret in yaml, 32+ characters, prod from CSS_JWT_SECRET. No secret literal in src/main/java
- [x] BCrypt via PasswordEncoder. No {noop}. Dev users only on the dev profile
- [x] Chain order: locked verb before /api/v1/**, then denyAll. No form login, no Basic, stateless
- [x] Health and springdoc open. env and heapdump still closed
- [x] @WebMvcTest covers 401, 403, and the senior call. One test issues a token and decodes it
- [x] Lab 4 tests still prove 201, 400, 404, 409 with a token. mvn -q verify is green
- [x] Auth page is ours, at http://localhost:8080/, from src/main/resources/static/
- [x] Page shows AGENT 403 and MANAGER success, hides the raw token, logout returns to 401
- [x] No user table, no Docker image, no target/ in git
