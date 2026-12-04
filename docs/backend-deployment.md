# Backend setup and deployment

## Local Windows development

Install JDK 21 and Stockfish. From the repository root in PowerShell, generate
runtime-only credentials (do not paste output/secrets into source or tickets):

```powershell
$token = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32)).ToLowerInvariant()
$hash = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($token))).ToLowerInvariant()
$env:HERMES_AUTH_TOKENS = "developer:USER:$hash"
$env:HERMES_CORS_ORIGINS = 'http://localhost:4200'
$env:STOCKFISH_PATH = 'D:\tools\stockfish\stockfish.exe' # replace with your installation
cd backend
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

In a second PowerShell session, supply the generated `$token` securely and call:

```powershell
Invoke-RestMethod http://localhost:8080/api/reviews/analyze -Method Post -Headers @{Authorization="Bearer $token"} -ContentType 'application/json' -Body '{"pgn":"[Result \"*\"]\n\n1. e4 e5 *","depth":8}'
```

For a throwaway local run you can skip credential generation entirely by
activating the `dev` profile. It generates a random process-only token, prints it
once in the startup log, and is refused when the `production` profile is active:

```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
```

The token changes on every restart. Never use this profile in a deployment.

The review endpoints need a real Stockfish binary. `stockfish.path` defaults to
`stockfish`, so the command must be on `PATH`; otherwise every analysis finishes
as `FAILED` with `ENGINE_UNAVAILABLE`. Set the binary explicitly for terminal
runs:

```powershell
$env:STOCKFISH_PATH = 'D:\tools\stockfish\stockfish.exe' # replace with your installation
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
```

In IntelliJ IDEA, use the committed `Backend (dev)` run configuration, which sets
`SPRING_PROFILES_ACTIVE=dev` and `STOCKFISH_PATH`; edit the path if your
installation differs. `application-dev.properties` also defaults `stockfish.path`
to `D:/tools/stockfish/stockfish.exe`, and the environment variable wins when set.

If you edit a `.properties` file instead, use forward slashes
(`stockfish.path=D:/tools/stockfish/stockfish.exe`). A backslash is an escape
character there, so `D:\tools\...` becomes `D:<TAB>ools...`; quotes are kept
literally. Also use the `stockfish.path` key, not `STOCKFISH_PATH`, which is only
an environment-variable name. `GET /api/coach/status` reports `engine: CONFIGURED` only
when the configured binary can actually be resolved, so a `NOT_CONFIGURED` value
means reviews will fail until the path is fixed.

Linux/macOS: set the same authentication variables using your secret manager,
set `STOCKFISH_PATH` (for example `/usr/games/stockfish` after installing the
distro package), then `cd backend && ./mvnw clean verify && ./mvnw spring-boot:run`.
The Maven wrapper pins Maven 3.10.0. Tests generate their own ephemeral credentials
and do not need production credentials. Real-engine tests use `STOCKFISH_PATH`,
then the local development path, then `PATH`; a misconfigured `STOCKFISH_PATH`
fails, and CI fails when no engine is available.

## Docker / Compose (repository root)

The repository already contains the hardened backend image (`Dockerfile`) and
`compose.yaml`. The frontend has its own multi-stage image in
`frontend/Dockerfile`; nginx serves the Angular build and proxies `/api/` to the
Compose `backend` service. You do **not** need a second `backend/Dockerfile` or a
duplicate `docker-compose.yml`.

### Local stack with a generated token

The backend stores only SHA-256 token hashes, so the raw bearer token is not in
Compose or in the image. Generate a fresh token, start the stack, and print the
token once:

```powershell
.\scripts\docker-dev.ps1
```

Open the printed URL, paste the printed token into the Connect screen, and use
the app. Docker assigns a free loopback port to the frontend (and to the
backend), so this stack cannot collide with another Docker project that already
owns 8080/8081. The script reads the real mapping with
`docker compose port frontend 8080` and prints it. Re-running the script
generates a new token and restarts the stack. Stop it with:

```powershell
.\scripts\docker-dev.ps1 -Down
```

If PowerShell blocks the script, run it with
`powershell -ExecutionPolicy Bypass -File .\scripts\docker-dev.ps1`.

The script sets `HERMES_AUTH_TOKENS` in the current PowerShell session for
Compose. It does not write the token or hash to `.env`, source files, or the
backend logs. Both services bind only to `127.0.0.1`. Leave `FRONTEND_PORT` and
`BACKEND_PORT` unset to let Docker pick free host ports. Pin them only when you
need a stable address, for example `$env:FRONTEND_PORT = '8082'`.

If you start Compose without the script, read the assigned URL with:

```powershell
docker compose port frontend 8080
```

### Manual token generation

To use your own long-lived local token, generate it and its hash in PowerShell:

```powershell
$bytes = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$rng.Dispose()
$token = [Convert]::ToBase64String($bytes).Replace('+', '-').Replace('/', '_').TrimEnd('=')
$sha = [Security.Cryptography.SHA256]::Create()
$hash = ($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($token)) | ForEach-Object { $_.ToString('x2') }) -join ''
$sha.Dispose()
$env:HERMES_AUTH_TOKENS = "developer:USER:$hash"
docker compose up --build -d
```

Keep `$token` in a password manager and paste it into the Connect screen. Never
put the raw token in `compose.yaml`, `.env`, a Docker build argument, or source
control. Use a secret manager for any shared or production deployment.

### Backend-only checks

```powershell
docker compose config --quiet
docker compose up --build -d backend
docker compose exec backend curl --fail --silent http://127.0.0.1:8080/actuator/health/readiness
python scripts/container-smoke.py
docker compose down
```

By default the backend is published only on a Docker-assigned loopback port.
Probe it from inside the container (as above), or use
`docker compose port backend 8080` to find the loopback mapping. Set
`$env:BACKEND_PORT = '8080'` to pin it.

The smoke script independently generates temporary credentials and starts/removes
its own random-port, read-only container. It exercises real-engine sync/async
review parity, ownership, authentication, readiness/liveness and the non-root UID.
It is also run by CI. No PGN fixture or calibration directory is copied into the
Docker context: `.dockerignore` is an allowlist of Maven files and backend sources.

### Frontend image notes

`frontend/Dockerfile` builds with Node 22 and serves with the unprivileged nginx
image on port 8080. Compose publishes it on `127.0.0.1` using a Docker-assigned
host port unless `FRONTEND_PORT` is set, and runs it read-only with a small
`/tmp` tmpfs, no Linux capabilities, a PID cap and no-new-privileges. Nginx
proxies only `/api/`; actuator and metrics are not published through the
frontend. The proxy read timeout is 135 seconds so long-running reviews are not
cut off at nginx's 60-second default.

Multi-stage build uses digest-pinned Temurin JDK/JRE 21 Ubuntu Noble images;
runtime installs the distribution's compatible Stockfish, not a Windows binary.
This engine is **not promised to be Stockfish 19** used by the calibration report.
Record `docker run --rm --entrypoint dpkg-query hermes-chess-coach:local -W stockfish`
with deployment evidence. Apt repositories/security fixes evolve: this is a
repeatable build recipe, not a bit-for-bit hermetic archive. For immutable
promotion, build once, scan, and deploy the resulting image digest. Rebuild with
reviewed new base digests for security updates; keep Stockfish GPL notices/source
availability obligations when redistributing the image. No engine binaries are
committed to Git.

Compose applies UID/GID 10001, read-only rootfs, 64 MiB tmpfs, no capabilities,
no-new-privileges, init/reaping, 128 PID cap, rotated logs, 2 CPU and 1536 MiB memory.
The JVM heap is capped at 50% of container memory, leaving space for two native
engines, NNUE/hash, thread stacks and metaspace. Start with **2 CPUs / 1.5 GiB**;
measure long-game workloads before reducing limits or raising quotas. The image
has a JRE, no build tools/compiler, and a curl readiness healthcheck. Docker health
is an observation, not an automatic restart-on-unhealthy policy.

Jobs/results/counters are in-memory, lost on restart. The coach dataset is the
only persistent state: Compose bind-mounts `./data/coach` so imported games
survive container recreation. No database or schema migrations are required.
Do not scale replicas behind round-robin: ownership state, job lookup, quotas,
caches, permits and the coach dataset are instance-local.

## Environment and safe defaults

| Variable/property | Default / requirement |
| --- | --- |
| `HERMES_AUTH_TOKENS` | **Required**, `identity:USER:<sha256>` entries separated by `;`; OPS for metrics |
| `HERMES_AUTH_DEV_TOKEN` | `false`; when `true` (or the `dev` profile) generates a one-time token if the above is empty. Refused with the `production` profile |
| `HERMES_CORS_ORIGINS` | Empty; exact frontend origins, comma separated |
| `STOCKFISH_PATH` | `stockfish` on PATH locally; `/usr/games/stockfish` in image |
| `SPRING_PROFILES_ACTIVE` | `production` in image; no profile disables auth |
| `HERMES_RATE_REQUESTS_PER_MINUTE` | 240 per identity |
| `HERMES_RATE_REVIEWS_PER_MINUTE` | 12 review attempts per identity |
| `REVIEW_MAX_ACTIVE_PER_CALLER` | 2 queued/running sync+async |
| `REVIEW_MAX_PLIES` | 512 |
| `COACH_ACCOUNTS` | Empty; up to two Chess.com usernames to analyse |
| `COACH_TIME_ZONE` | `UTC`; time zone that defines the previous-day boundary, e.g. `Europe/Paris` |
| `COACH_DATA_DIR` | `data/coach`; JSON dataset directory |
| `COACH_ANALYSIS_DEPTH` | 12; imported-game review depth, 1–20 |
| `COACH_MAX_GAMES_PER_ACCOUNT` | 50; safety cap for one day's games per account, 1–50 |
| `COACH_PRACTICE_ANALYSIS_DEPTH` | 12; live practice classification depth, 1–20 |
| `COACH_PUZZLE_ANALYSIS_DEPTH` | 12; puzzle attempt depth, 1–20 |
| `COACH_SCHEDULE_ENABLED` | `true`; daily background refresh. Manual refresh always works |
| `COACH_SCHEDULE_CRON` | `0 0 8 * * *`; Spring cron, evaluated in `COACH_TIME_ZONE` |
| `COACH_NOTIFY_DISCORD_WEBHOOK` | Empty; Discord webhook for the daily summary |
| `COACH_NOTIFY_TELEGRAM_BOT_TOKEN` | Empty; Telegram bot token (with chat id) |
| `COACH_NOTIFY_TELEGRAM_CHAT_ID` | Empty; Telegram chat/channel id |
| `COACH_NOTIFY_WEBHOOK_URL` | Empty; generic JSON webhook receiving `{"text":"..."}` |
| `COACH_NOTIFY_EMAIL_TO` / `COACH_NOTIFY_EMAIL_FROM` | Empty; email summary recipients/sender |
| `SPRING_MAIL_HOST` / `SPRING_MAIL_PORT` / `SPRING_MAIL_USERNAME` / `SPRING_MAIL_PASSWORD` | Empty/unset; standard Spring Mail settings for email summaries |
| `COACH_AI_ENABLED` | `false`; enables the optional local Ollama narrative. Rule-based plan always works |
| `COACH_AI_URL` | `http://localhost:11434`; Ollama base URL, must be http(s) without credentials |
| `COACH_AI_MODEL` | `llama3.2`; Ollama model name |
| `COACH_AI_TIMEOUT_SECONDS` | 25; AI request timeout, 1–120 |
| `JAVA_TOOL_OPTIONS` | Image: 50% heap, exit on OOM; keep native-memory headroom |

Other Spring properties, defaults and units are listed in
[async limits](asynchronous-game-reviews.md) and [operations](backend-operations.md).
Override via a protected external Spring config file or `SPRING_APPLICATION_JSON`
from your hosting secret/config facility; never commit it. Compose intentionally
passes only auth/CORS and coach settings; add other settings explicitly to its
environment block if needed. Store raw bearer tokens in a secret manager, not
Compose/YAML files. Hashes are also sensitive operational configuration. Container administrators
can inspect environment values; this is not isolation from the host operator.

Set `COACH_TIME_ZONE` to the player's local zone so the previous-day boundary
matches what Chess.com showed. For the optional AI coach, Compose adds a
`host.docker.internal:host-gateway` mapping and defaults `COACH_AI_URL` to
`http://host.docker.internal:11434`, so an Ollama server running on the host is
reachable. When running the backend directly, use
`http://localhost:11434`. The coach degrades to the rule-based plan if the model
is disabled, offline or returns an unusable response.

## Reverse proxy and hosting acceptance

`deploy/nginx.conf` is an example inside nginx's `http {}` context. Replace the
hostname/certificate paths; provision valid TLS certificates externally. The
proxy permits `/api/` only, buffers request bodies, caps bytes, limits per-IP
connections/requests, uses idle header/body timeouts and bounds upstream waits.
Actuator remains private via loopback/SSH tunnel. Nginx errors may be HTML, not
review JSON. Configure your frontend to handle non-JSON network/proxy failures.

**Important:** `client_body_timeout` is an idle timeout between reads, not an
absolute upload timeout. Your hosting load balancer must enforce an absolute
body deadline (recommended 15s), TLS handshake/header deadlines and aggregate
connection limits. A drip-fed body can otherwise occupy proxy resources
indefinitely within the idle timeout. Do not silently claim protection from
all slow clients. Validate these controls at the actual hosting boundary.

Do not publish the backend beyond loopback. For a host reverse proxy, set
`BACKEND_PORT=8080` (or update `deploy/nginx.conf`) because the default Compose
mapping uses a Docker-assigned loopback port. Apply firewall, log/disk quotas and
container CPU/memory/PID limits. Keep health and OPS metrics private. A readiness
probe performs cached bounded UCI startup, not a full search; liveness is independent.
Rotate/revoke credentials by updating hashes and restarting; no automatic token
expiry or self-service account administration is provided.

## Verification / CI

`.github/workflows/backend.yml` uses SHA-pinned supported checkout/setup-java,
read-only repository permissions, Java 21, distro Stockfish, full `clean verify`,
Docker build and the real API smoke script. No deployment or image push occurs.
No formatter/static analyzer was previously configured; CI checks whitespace,
compiles and runs tests rather than introducing a broad formatting rewrite.
Check hosted Actions after push: local verification cannot prove GitHub runner
availability or network access to Maven Central/JitPack. Dependency versions are
managed by Boot 4.1.2; chesslib remains pinned at 1.3.7. A new CVE feed/image scanner
is a release-operations responsibility; a code security review is not a CVE scan.

Production release remains **NO-GO until** real TLS/proxy absolute deadlines,
firewall and deployment-specific load/memory tests are verified. Successful local
tests/container smoke establish MVP functionality, not blanket hosting readiness.

References: [Dockerfile](https://docs.docker.com/reference/dockerfile/),
[Compose services](https://docs.docker.com/reference/compose-file/services/),
[nginx core timeouts](https://nginx.org/en/docs/http/ngx_http_core_module.html),
[Actions security](https://docs.github.com/en/actions/security-for-github-actions/security-guides/security-hardening-for-github-actions).
