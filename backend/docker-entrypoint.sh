#!/bin/sh
set -eu
PORT="${PORT:-8080}"
export PORT
export SELF_BASE_URL="${SELF_BASE_URL:-http://127.0.0.1:${PORT}}"
export BYBIT_BASE_URL="${BYBIT_BASE_URL:-http://127.0.0.1:${PORT}/bybit-mock}"
exec java -XX:MaxRAMPercentage=75 -jar /app/clearsight.jar
