# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk-noble@sha256:a09e64f4976df9c4f2029c6abe64fc26f069a342ec9a7f147dce7b1933ebda16 AS build
WORKDIR /build
COPY backend/.mvn .mvn
COPY backend/mvnw backend/pom.xml ./
RUN chmod 755 mvnw && ./mvnw -B -ntp dependency:go-offline
COPY backend/src src
# CI runs the full suite separately with a real Stockfish installation.
RUN ./mvnw -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre-noble@sha256:ac595159aa2209f07a2331efa8a8ce4278b77a7b76a9365a0f173786d5067a9e AS runtime
RUN apt-get update && apt-get install -y --no-install-recommends stockfish curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 hermes && useradd --uid 10001 --gid hermes --no-create-home hermes
WORKDIR /app
COPY --from=build --chown=root:root /build/target/backend-0.0.1-SNAPSHOT.jar /app/backend.jar
USER 10001:10001
ENV STOCKFISH_PATH=/usr/games/stockfish \
    SPRING_PROFILES_ACTIVE=production \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=12s --start-period=60s --retries=3 \
    CMD curl --fail --silent --max-time 10 http://127.0.0.1:8080/actuator/health/readiness > /dev/null || exit 1
ENTRYPOINT ["java", "-jar", "/app/backend.jar"]
