# syntax=docker/dockerfile:1

# --- Stage 1: Build React + TypeScript frontend (same-origin behind Nginx) ---
FROM node:24-bookworm-slim AS frontend-builder
WORKDIR /build/frontend

COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci

COPY frontend/ ./

# Keep same-origin relative API/WS calls by default (auth already defaults to 'api' in realSession.ts).
ARG VITE_API_BASE_URL=""
ARG VITE_CINEMA_ADMIN_DATA_SOURCE=mock
ARG VITE_CINEMA_ADMIN_ACCOUNT_SOURCE=api
ARG VITE_CINEMA_ADMIN_MOVIE_SOURCE=api
ARG VITE_CINEMA_CATALOGUE_SOURCE=api
ARG VITE_CINEMA_VNPAY_REFUND_ACTIONS_ENABLED=false

ENV VITE_API_BASE_URL=${VITE_API_BASE_URL} \
    VITE_CINEMA_ADMIN_DATA_SOURCE=${VITE_CINEMA_ADMIN_DATA_SOURCE} \
    VITE_CINEMA_ADMIN_ACCOUNT_SOURCE=${VITE_CINEMA_ADMIN_ACCOUNT_SOURCE} \
    VITE_CINEMA_ADMIN_MOVIE_SOURCE=${VITE_CINEMA_ADMIN_MOVIE_SOURCE} \
    VITE_CINEMA_CATALOGUE_SOURCE=${VITE_CINEMA_CATALOGUE_SOURCE} \
    VITE_CINEMA_VNPAY_REFUND_ACTIONS_ENABLED=${VITE_CINEMA_VNPAY_REFUND_ACTIONS_ENABLED}

RUN npm run build

# --- Stage 2: Build Spring Boot executable JAR ---
FROM eclipse-temurin:21-jdk-noble AS backend-builder
WORKDIR /build/backend

COPY backend/mvnw ./mvnw
COPY backend/.mvn ./.mvn
COPY backend/pom.xml ./pom.xml

# Normalize Windows CRLF if present and warm up Maven Wrapper + dependencies with retry.
RUN sed -i 's/\r$//' mvnw .mvn/wrapper/maven-wrapper.properties \
    && chmod +x mvnw \
    && (./mvnw --batch-mode --no-transfer-progress dependency:go-offline \
        || (sleep 5 && ./mvnw --batch-mode --no-transfer-progress dependency:go-offline))

COPY backend/src ./src

RUN ./mvnw --batch-mode --no-transfer-progress package -DskipTests \
    && set -- target/cinema-*.jar \
    && jar_path="" \
    && for candidate in "$@"; do \
         case "$candidate" in *.original) continue ;; esac; \
         jar_path="$candidate"; break; \
       done \
    && test -n "$jar_path" \
    && cp "$jar_path" /build/cinema.jar

# --- Stage 3: Runtime container (Nginx + JRE 21, non-root, single origin) ---
FROM eclipse-temurin:21-jre-noble AS runtime

RUN apt-get update \
    && apt-get install -y --no-install-recommends nginx gettext-base curl fontconfig ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system cinema \
    && useradd --system --gid cinema --home-dir /nonexistent --shell /usr/sbin/nologin cinema \
    && mkdir -p /app /usr/share/cinema/html /etc/cinema /var/lib/cinema/movie-images /tmp/nginx \
    && chown -R cinema:cinema /app /var/lib/cinema /tmp/nginx

COPY --from=backend-builder --chown=cinema:cinema /build/cinema.jar /app/cinema.jar
COPY --from=frontend-builder /build/frontend/dist /usr/share/cinema/html
COPY deploy/nginx/nginx.conf.template /etc/cinema/nginx.conf.template
COPY deploy/docker/entrypoint.sh /usr/local/bin/cinema-entrypoint.sh

RUN sed -i 's/\r$//' /etc/cinema/nginx.conf.template /usr/local/bin/cinema-entrypoint.sh \
    && chmod 0755 /usr/local/bin/cinema-entrypoint.sh

USER cinema
WORKDIR /app

ENV SPRING_PROFILES_ACTIVE=prod \
    PORT=8080 \
    CINEMA_BACKEND_ADDRESS=127.0.0.1 \
    CINEMA_BACKEND_PORT=18080 \
    CINEMA_NGINX_WORKERS=2 \
    CINEMA_MOVIE_STORAGE_ROOT=/var/lib/cinema/movie-images \
    CINEMA_JAVA_OPTS="-XX:MaxRAMPercentage=60.0 -XX:+ExitOnOutOfMemoryError"

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD curl -fsS "http://127.0.0.1:${PORT}/actuator/health" >/dev/null || exit 1

ENTRYPOINT ["/usr/local/bin/cinema-entrypoint.sh"]
