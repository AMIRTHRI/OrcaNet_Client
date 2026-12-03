#!/usr/bin/env bash
# Retry transient dependency/repository/network failures with bounded exponential backoff.
# Compilation errors and test assertion failures fail immediately.
set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG_FILE="${RUNNER_TEMP:-${TMPDIR:-/tmp}}/orcanet-gradle-${$}.log"

if [[ $# -eq 0 ]]; then
  echo "Usage: $0 <gradle task and arguments>" >&2
  exit 2
fi

MAX_ATTEMPTS="${GRADLE_RETRY_MAX_ATTEMPTS:-5}"

for attempt in $(seq 1 "$MAX_ATTEMPTS"); do
  gradle_args=(--no-daemon --stacktrace --max-workers=2)
  if [[ "$attempt" -gt 1 ]]; then
    gradle_args+=(--refresh-dependencies)
  fi

  set +e
  "$ROOT_DIR/gradlew" "${gradle_args[@]}" "$@" 2>&1 | tee "$LOG_FILE"
  status=${PIPESTATUS[0]}
  set -e

  if [[ "$status" -eq 0 ]]; then
    rm -f "$LOG_FILE"
    exit 0
  fi

  if ! grep -Eiq 'Could not (GET|HEAD|download|resolve)|HTTP.*(429|500|502|503|504)|Read timed out|Connection reset|UnknownHostException|Temporary failure in name resolution|SocketTimeoutException|Could not resolve all files' "$LOG_FILE"; then
    rm -f "$LOG_FILE"
    exit "$status"
  fi

  if [[ "$attempt" -eq "$MAX_ATTEMPTS" ]]; then
    echo "ERROR: Dependency/network failure persisted after ${MAX_ATTEMPTS} attempts." >&2
    rm -f "$LOG_FILE"
    exit "$status"
  fi

  delay=$((15 * attempt))
  echo "Detected a transient dependency/network failure; retrying (${attempt}/${MAX_ATTEMPTS}) in ${delay}s with refreshed dependencies..." >&2
  sleep "$delay"
done
