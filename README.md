# Hermes Chess Coach

Java 21 / Spring Boot backend for Chess.com imports, PGN/FEN replay, bounded
Stockfish reviews, Chess.com-inspired move classifications and player statistics.
Angular integration is planned; no frontend work is part of backend finalization.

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
the application requires externally configured `HERMES_AUTH_TOKENS`; see the
deployment guide for secure, generated development credentials.

The Docker build uses digest-pinned Java 21 images, installs Linux Stockfish,
and runs as a non-root user. `docker compose up --build -d` requires token hashes
in the environment and binds only to loopback. Never expose Tomcat directly to
the Internet; TLS and hosting timeout/connection controls remain required.

This independent project is not affiliated with Chess.com. Brilliant labels are
approximations, not reproductions of proprietary Chess.com classifications.
