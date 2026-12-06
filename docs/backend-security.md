# Backend access control

The backend uses Spring Security 7.1.2 (managed by Spring Boot 4.1.2), stateless
opaque bearer authentication with **local** token introspection. It makes no
remote identity-provider call and has no account database, login form, Basic
authentication, browser session, cookies, or password reset feature.

## Configuration (all profiles, including local development)

`HERMES_AUTH_TOKENS` is mandatory in every deployed environment. Missing or
malformed configuration prevents startup; there is no production fallback. The
single exception is an explicit local development switch: `hermes.auth.dev-token=true`
(or the `dev` profile) generates a random token for that process, logs it once, and
refuses to run when the `production` profile is active. Outside that switch the
backend never creates credentials. Format:

```text
alice:USER:<sha256-of-alice-token>;operations:OPS:<sha256-of-operations-token>
```

Generate at least 32 cryptographically random bytes per token and encode as
64 hex characters. Store only SHA-256 hex digests in server configuration.
Never use human passwords as tokens. Each of at most 64 configured identities
has a unique digest and a stable, operator-selected name (letters, digits,
underscore/hyphen, 1–64 characters). USER can use APIs; OPS additionally accesses
operational endpoints. OPS does **not** bypass job ownership. Constant-time
digest comparisons are used; raw bearer tokens are neither stored nor logged,
except for the one-time generated development token described above. That token
is ephemeral and must never be used outside a local development process.

Send `Authorization: Bearer <raw-token>` on every API request. Invalid/missing
authentication returns sanitized JSON 401 (`UNAUTHORIZED`), not a login redirect.
No token is accepted from query parameters or cookies. Tokens do not expire
automatically: revoke/rotate by updating hashes and restarting this small,
operator-managed deployment. Restart also loses all in-memory jobs/results.
Keep names stable when rotating if preserving ownership in an unchanged process
ever becomes supported. Never reuse identities for unrelated people.

Bearer tokens require **HTTPS** outside loopback/trusted container networks.
Protect configuration and terminate TLS at the documented reverse proxy. Do not
publish the backend port directly on an untrusted network. A proxy must rate-limit
unauthenticated traffic, connections and slow bodies; authenticated quotas do not
replace network abuse protection.

## Ownership and quotas

Status, result and cancellation check the submitting authenticated identity before
returning data or applying cancellation. Cross-user requests return 403
`JOB_FORBIDDEN`; unknown/expired/evicted IDs return 404 `JOB_NOT_FOUND`. Names in
PGN headers and caller-supplied owner fields never set ownership. Review response
and statistics schemas are unchanged. Trusted direct Java service callers without
a SecurityContext use a reserved internal identity, never exposed by HTTP.

Coach data follows the same rule. The bearer-token principal selects the owner,
which must match `[A-Za-z0-9_-]{1,64}`; datasets, puzzles, training history and
practice games are stored and read under that owner. The browser cannot supply or
change it. A non-default owner's files live in `<COACH_DATA_DIR>/<owner>/`. Demo
mode merely masks names; it is not an authorization boundary and should sit
behind an authenticating proxy such as Cloudflare Access.

- `hermes.rate.requests-per-minute`: 240 authenticated requests per identity,
  including polls and operations requests.
- `hermes.rate.reviews-per-minute`: 12 review POSTs per identity, shared between
  synchronous and async endpoints. Rejected/invalid review attempts count.
- `review.jobs.max-active-per-caller`: 2 queued/running reviews per identity,
  shared by sync/async. HTTP defaults enforce this in addition to global limits.

Fixed one-minute monotonic windows have bounded state (configured identities only).
Window boundaries can allow two adjacent bursts. Quotas are single-instance and
reset on restart. Rate exhaustion returns 429 `RATE_LIMITED` and `Retry-After`;
active-review exhaustion returns 429 `CALLER_JOB_QUOTA`. Authentication and rate
checks run **before** body buffering. Async body-read time now counts toward the
same whole-request deadline as synchronous reviews. Engine cleanup continues
outside lifecycle monitors; logical cancellation does not promise instantaneous
physical OS process exit.

## Browser / Angular contract

`HERMES_CORS_ORIGINS` is a comma-separated list of exact frontend origins, for
example `http://localhost:4200` during development or an HTTPS frontend origin
in production. Default is empty (no cross-origin clients). When the frontend is
served by the Compose nginx container, `/api/` is proxied same-origin, so CORS can
stay empty; set this only when the browser calls the backend on another origin.
Wildcards, URL paths, userinfo/query/fragment are rejected. CORS allows
GET/POST/DELETE, Authorization and Content-Type, and exposes
Location/Retry-After. Cookies/credentials mode is
disabled. CSRF is disabled only because authentication is exclusively an explicit
Authorization bearer header, not automatically supplied browser credentials.

Future Angular code should attach the token using an interceptor, use
`withCredentials: false`, handle 401/403/429, poll at roughly one-second intervals,
and honor Retry-After. Do not bake tokens into Angular bundles, source control,
URLs or analytics. For a private MVP use operator-provisioned tokens held in
memory; public self-service users should later use a real OIDC provider, without
adding ad-hoc account management to this backend.

Only status-only liveness/readiness probes are anonymous. Other actuator access
requires OPS; only explicitly exposed read-only health/metrics are available.
Exception messages, binding details, filesystem paths and stack traces are not
returned. Spring Security's firewall rejects ambiguous paths before body reads.

Reference: [pinned Spring Security opaque-token configuration](https://github.com/spring-projects/spring-security/blob/7.1.2/docs/modules/ROOT/pages/servlet/oauth2/resource-server/opaque-token.adoc).
