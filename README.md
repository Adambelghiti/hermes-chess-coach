# Hermes Chess Coach

Java 21 / Spring Boot backend for Chess.com imports, PGN/FEN replay, bounded
Stockfish reviews, Chess.com-inspired move classifications and player statistics,
with an Angular frontend for imports, review and dashboards.

## Backend guides

- [Local setup, Docker and production deployment](docs/backend-deployment.md)
- [API schemas and Angular integration contract](docs/backend-api.md)
- [Authentication, ownership, CORS and caller quotas](docs/backend-security.md)
- [Resource safety, health and metrics](docs/backend-operations.md)
- [Async review lifecycle and limits](docs/asynchronous-game-reviews.md)
- [Player statistics](docs/player-performance-statistics.md)
- [Brilliant approximation and calibration limitations](docs/brilliant-calibration.md)

Run tests: `cd backend` then `./mvnw clean verify` (Windows: `./mvnw.cmd clean verify`).
Install Stockfish and set `STOCKFISH_PATH` to enable real-engine tests. Starting
the application requires `HERMES_AUTH_TOKENS` unless you activate the explicit
`dev` profile, which prints a random, process-only bearer token at startup:

```powershell
cd backend
$env:STOCKFISH_PATH = 'D:\tools\stockfish\stockfish.exe' # replace with your installation
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
```

Copy the token from the `Generated a development bearer token` log line. In
IntelliJ IDEA, select the committed `Backend (dev)` run configuration, or add
`--spring.profiles.active=dev` (or `SPRING_PROFILES_ACTIVE=dev`) to your own run
configuration, and set `STOCKFISH_PATH` so reviews can start the engine. Never
activate the `dev` profile in a deployment; see the security and deployment guides.

The Docker build uses digest-pinned Java 21 and Node 22 images, installs Linux
Stockfish, serves Angular through an unprivileged nginx container, and runs both
services as non-root users. For a local stack with a freshly generated token,
run `.\scripts\docker-dev.ps1` and open the URL it prints. Docker assigns free
loopback ports, so the stack does not collide with other Docker projects on
8080/8081. Paste the printed token into the frontend. The stack binds only to
loopback. Never expose Tomcat directly to the Internet; TLS and hosting
timeout/connection controls remain required. See
[Docker and deployment](docs/backend-deployment.md#docker--compose-repository-root).

This independent project is not affiliated with Chess.com. Brilliant labels are
approximations, not reproductions of proprietary Chess.com classifications.
