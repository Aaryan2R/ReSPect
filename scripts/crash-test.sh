#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAR="${ROOT}/target/respect.jar"
PORT="${RESPECT_TEST_PORT:-16380}"
WORK="$(mktemp -d)"
AOF="${WORK}/respect.aof"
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

start_server() {
  java -jar "${JAR}" --port "${PORT}" --aof-file "${AOF}" --fsync always \
    >"${WORK}/server.log" 2>&1 &
  SERVER_PID=$!
  for _ in $(seq 1 100); do
    if ! kill -0 "${SERVER_PID}" 2>/dev/null; then
      cat "${WORK}/server.log" >&2
      echo "Server exited before becoming ready." >&2
      exit 1
    fi
    if exec 3<>"/dev/tcp/127.0.0.1/${PORT}" 2>/dev/null; then
      printf 'PING\r\n' >&3
      if IFS= read -r -t 1 response <&3 && [[ "${response}" == "+PONG" ]]; then
        exec 3<&- 3>&-
        return
      fi
      exec 3<&- 3>&-
    fi
    sleep 0.1
  done
  cat "${WORK}/server.log" >&2
  echo "Timed out waiting for the server." >&2
  exit 1
}

send_inline() {
  local command="$1"
  exec 3<>"/dev/tcp/127.0.0.1/${PORT}"
  printf '%s\r\n' "${command}" >&3
  IFS= read -r -t 2 response <&3 || { exec 3<&- 3>&-; return 1; }
  if [[ "${response}" == '$'* ]]; then
    IFS= read -r -t 2 response <&3 || { exec 3<&- 3>&-; return 1; }
  fi
  exec 3<&- 3>&-
  printf '%s' "${response}"
}

start_server
[[ "$(send_inline 'SET durable acknowledged')" == "+OK" ]] || {
  echo "Could not write the crash-test value." >&2
  exit 1
}
kill -9 "${SERVER_PID}"
wait "${SERVER_PID}" 2>/dev/null || true
SERVER_PID=""

start_server
[[ "$(send_inline 'GET durable')" == 'acknowledged' ]] || {
  echo "AOF replay did not restore the value after a forced process crash." >&2
  exit 1
}
echo "PASS: AOF recovery restored the value after a forced process crash."
