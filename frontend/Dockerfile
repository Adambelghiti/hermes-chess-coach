# syntax=docker/dockerfile:1

# Build the Angular application with the Node version supported by Angular 21.
FROM node:22-alpine@sha256:1314fb30ec37592d5845e5a160d522c0e680972aa534549940b8d73bde88481a AS build
WORKDIR /app

# Install dependencies from the lockfile before copying sources so the layer
# cache survives normal application edits.
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund

COPY . .
RUN npm run build

# Serve the static build as a non-root user. The unprivileged image listens on
# 8080 and keeps its PID/temp files under /tmp.
FROM nginx/nginx-unprivileged:1.30-alpine@sha256:00dd7b9d89a7683b2681184cbaa9535aa98d93d3a138ddd9ad323a16f000e35c AS runtime

COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/hermes-chess-coach/browser /usr/share/nginx/html

EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD curl --fail --silent --max-time 4 http://127.0.0.1:8080/ > /dev/null || exit 1
