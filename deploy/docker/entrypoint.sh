#!/usr/bin/env bash
set -euo pipefail

export PORT="${PORT:-8080}"
export CINEMA_BACKEND_PORT="${CINEMA_BACKEND_PORT:-18080}"
export CINEMA_NGINX_WORKERS="${CINEMA_NGINX_WORKERS:-2}"

if ! [[ "${PORT}" =~ ^[0-9]+$ ]] || (( PORT < 1024 || PORT > 65535 )); then
    echo "Invalid PORT '${PORT}': expected an unprivileged port between 1024 and 65535." >&2
    exit 1
fi

if ! [[ "${CINEMA_BACKEND_PORT}" =~ ^[0-9]+$ ]] || (( CINEMA_BACKEND_PORT < 1024 || CINEMA_BACKEND_PORT > 65535 )); then
    echo "Invalid CINEMA_BACKEND_PORT '${CINEMA_BACKEND_PORT}': expected 1024..65535." >&2
    exit 1
fi

if [[ "${PORT}" == "${CINEMA_BACKEND_PORT}" ]]; then
    echo "PORT and CINEMA_BACKEND_PORT must not be identical (${PORT})." >&2
    exit 1
fi

if ! [[ "${CINEMA_NGINX_WORKERS}" =~ ^[0-9]+$ ]] || (( CINEMA_NGINX_WORKERS < 1 || CINEMA_NGINX_WORKERS > 16 )); then
    echo "Invalid CINEMA_NGINX_WORKERS '${CINEMA_NGINX_WORKERS}': expected 1..16." >&2
    exit 1
fi

mkdir -p /tmp/nginx/client_body /tmp/nginx/proxy /tmp/nginx/fastcgi /tmp/nginx/uwsgi /tmp/nginx/scgi

envsubst '${PORT} ${CINEMA_BACKEND_PORT} ${CINEMA_NGINX_WORKERS}' < /etc/cinema/nginx.conf.template > /tmp/nginx/nginx.conf
nginx -t -c /tmp/nginx/nginx.conf

# Split optional JVM flags safely when provided.
java_opts=()
if [[ -n "${CINEMA_JAVA_OPTS:-}" ]]; then
    read -r -a java_opts <<< "${CINEMA_JAVA_OPTS}"
fi

backend_pid=""
nginx_pid=""

shutdown() {
    trap - TERM INT
    if [[ -n "${nginx_pid}" ]] && kill -0 "${nginx_pid}" 2>/dev/null; then
        kill -QUIT "${nginx_pid}" 2>/dev/null || true
    fi
    if [[ -n "${backend_pid}" ]] && kill -0 "${backend_pid}" 2>/dev/null; then
        kill -TERM "${backend_pid}" 2>/dev/null || true
    fi
    if [[ -n "${nginx_pid}" ]]; then
        wait "${nginx_pid}" 2>/dev/null || true
    fi
    if [[ -n "${backend_pid}" ]]; then
        wait "${backend_pid}" 2>/dev/null || true
    fi
}

trap 'shutdown; exit 0' TERM INT

java -Duser.timezone=UTC -Djava.awt.headless=true "${java_opts[@]}" -jar /app/cinema.jar &
backend_pid=$!

nginx -c /tmp/nginx/nginx.conf -g 'daemon off;' &
nginx_pid=$!

set +e
wait -n "${backend_pid}" "${nginx_pid}"
exit_code=$?
set -e

echo "A supervised container process exited (code ${exit_code}); shutting down container." >&2
shutdown
exit "${exit_code}"
