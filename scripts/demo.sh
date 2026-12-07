#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAR="${ROOT}/target/respect.jar"
PORT="${RESPECT_DEMO_PORT:-6380}"
CLIENT="${RESPECT_DEMO_CLIENT:-bundled}"
WORK="$(mktemp -d)"
SERVER_PID=""

cleanup() {
  if [[ -n "${SERVER_PID}" ]] && kill -0 "${SERVER_PID}" 2>/dev/null; then
    kill "${SERVER_PID}" 2>/dev/null || true
    wait "${SERVER_PID}" 2>/dev/null || true
  fi
  rm -rf "${WORK}"
}
trap cleanup EXIT

[[ -f "${JAR}" ]] || { echo "Missing ${JAR}; run mvn package first." >&2; exit 1; }
case "${CLIENT}" in
  bundled)
    client() { java -jar "${JAR}" --cli --host 127.0.0.1 --port "${PORT}" "$@"; }
    ;;
  redis-cli)
    command -v redis-cli >/dev/null || { echo "redis-cli is not installed." >&2; exit 1; }
    client() { redis-cli --raw -h 127.0.0.1 -p "${PORT}" "$@"; }
    ;;
  *)
    echo "RESPECT_DEMO_CLIENT must be 'bundled' or 'redis-cli'." >&2
    exit 2
    ;;
esac

java -jar "${JAR}" --port "${PORT}" --aof-file "${WORK}/respect.aof" --fsync always \
  >"${WORK}/server.log" 2>&1 &
SERVER_PID=$!
for _ in $(seq 1 100); do
  if ! kill -0 "${SERVER_PID}" 2>/dev/null; then
    cat "${WORK}/server.log" >&2
    echo "Server exited during startup." >&2
    exit 1
  fi
  if grep -q "listening on" "${WORK}/server.log"; then
    break
  fi
  sleep 0.1
done
grep -q "listening on" "${WORK}/server.log" || {
  cat "${WORK}/server.log" >&2
  echo "Timed out waiting for the server." >&2
  exit 1
}

echo "Running the v1.0 command tour with ${CLIENT} on port ${PORT}."
deadline_ms="$(($(date +%s) * 1000 + 60000))"
if [[ "${CLIENT}" == "bundled" ]]; then
  {
    cat "${ROOT}/scripts/demo-commands.txt"
    printf '\nSET absolute value\nPEXPIREAT absolute %s\nTTL absolute\nQUIT\n' "${deadline_ms}"
  } >"${WORK}/demo-commands.txt"
  while IFS= read -r line || [[ -n "${line}" ]]; do
    [[ -z "${line}" || "${line}" == \#* ]] || printf '> %s\n' "${line}"
  done <"${WORK}/demo-commands.txt"
  java -jar "${JAR}" --cli --host 127.0.0.1 --port "${PORT}" <"${WORK}/demo-commands.txt"
else
  while IFS= read -r line || [[ -n "${line}" ]]; do
    [[ -z "${line}" || "${line}" == \#* ]] && continue
    read -r -a arguments <<<"${line}"
    printf '> %s\n' "${line}"
    client "${arguments[@]}"
  done <"${ROOT}/scripts/demo-commands.txt"
  echo '> SET absolute value'
  client SET absolute value
  echo "> PEXPIREAT absolute ${deadline_ms}"
  client PEXPIREAT absolute "${deadline_ms}"
  client TTL absolute
  client QUIT
fi

echo '> HELLO 3 (expected v1.0 unsupported-command error)'
set +e
client HELLO 3
status=$?
set -e
[[ "${status}" -ne 0 ]] || { echo "HELLO 3 unexpectedly succeeded." >&2; exit 1; }

echo "Demo complete."
