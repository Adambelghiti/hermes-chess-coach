# Backend finalization evidence

Verified locally on Windows with Java 21 and Docker Desktop's Linux/amd64 engine:

- `backend/.\mvnw.cmd clean verify`: **309 tests, 0 failures, 0 errors, 0 skipped**;
  executable Spring Boot jar packaged successfully.
- Digest-pinned `docker build -t hermes-chess-coach:local .`: passed from a
  source-only allowlisted context, without host Maven cache or Windows engine.
- `python scripts/container-smoke.py`: passed with distro Stockfish **16-1build1**;
  real two-ply PGN sync/async payload equality, unauthenticated denial, cross-user
  status/result/cancellation denial, owner cancellation, liveness/readiness, UID
  10001 and read-only/capability-dropped/limited runtime.
- `docker compose config --quiet`: passed using temporary non-secret validation
  configuration. Actual smoke used equivalent runtime restrictions via docker run.
- Workflow action SHAs resolved from the official checkout/setup-java repositories;
  hosted Actions execution is not implied by local Docker/Maven verification.
- Whitespace/staged-scope review: no calibration inputs, personal PGNs, credentials,
  executable binaries, generated jars or unrelated frontend changes included.

Security review covered the changed authorization/ownership boundaries, quota
races, injection, secrets, traversal, SSRF, unsafe deserialization, XSS/CSRF and
unsafe defaults. No new high/critical code finding was identified. This is not a
complete dependency CVE/image scan or a penetration test.

**Readiness decision: NO-GO for unqualified public production deployment.** The
secure single-instance MVP is functionally verified, but real TLS certificates,
nginx configuration against the hosting topology, absolute upload deadlines at
the load balancer, firewall policy and representative long-game/memory/load tests
remain deployment acceptance gates. The proxy example has not been exercised
with real certificates. No public deployment was attempted. See
[deployment](backend-deployment.md) for exact commands/configuration and
[API](backend-api.md) for future Angular integration.

Known product limitations remain in-memory jobs, cooperative Java cancellation,
best-effort native termination (unreaped slots quarantined until restart), bounded
depth/tactical evidence, approximate Brilliant labels, incomplete history-aware
engine evaluation, single-instance quotas and manually rotated non-expiring tokens.
Engine-version differences mean the shipped distro engine does not establish
Stockfish 19 calibration parity.
