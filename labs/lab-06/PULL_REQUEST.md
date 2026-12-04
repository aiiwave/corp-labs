# CSS-60 Rating 2: integration, correlation id, Docker, CI, freeze

- [x] Story IDs in the title. Same product as Labs 1-5. README "Downstream" names the call (`POST /notifications`), says it is a side effect after commit (a timeout completes the action), and what the row is afterwards (stays APPROVED, portal sees 200)
- [x] `RestClient` from `DownstreamProperties`. Both timeouts are that Duration. Dev yaml is still `2s`
- [x] Timeout and 429/5xx -> `DownstreamUnavailable`. Other 4xx -> `DownstreamRejected`. Both live in domain, no Spring import. Side effect: both are caught, the success status stays
- [x] Socket test: one-second sleep, 200ms client, unavailable type. 503 mock: call count is 1
- [x] Side effect -> success status, row stays on the new status, no second call for the same transition (`RentalStatusServiceTest`)
- [x] `CorrelationFilter` at HIGHEST_PRECEDENCE. Advice and 401/403 read MDC. Outbound POST repeats the header
- [x] Log pattern has `correlationId=%X{correlationId:-}`. The notifier line has no title, IIN, password, or bearer token
- [x] `/actuator/health` and `/actuator/info` only. metrics, env, and heapdump are 404
- [x] Dockerfile is a JRE and one jar, user `app`, no secret. `.dockerignore` excludes target and .env
- [x] `server.port` is `${PORT:8080}`. Local `docker run` health is 200 via host.docker.internal
- [x] `ci.yml`: Postgres 16, Temurin 21, `mvn -B -ntp verify`. No deploy job
- [x] Local container health is 200. Local env is 404. README has the docker run command and the Actions run. No public host
- [x] `CHANGELOG.md` lists Rating 2 and "bug fixes only". No new endpoint after local health works
- [x] `mvn -q verify` is green. Lab 3 counts and Lab 4 statuses still hold. No target/ in git
