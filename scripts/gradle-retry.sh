#!/usr/bin/env bash
# Retry only dependency/repository/network failures. Compilation and test assertion failures
# fail immediately so CI never disguises a real code regression as a transient network issue.
set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG_FILE="${RUNNER_TEMP:-${TMPDIR:-/tmp}}/orcanet-gradle-${$}.log"

if [[ $# -eq 0 ]]; then
  echo "Usage: $0 <gradle task and arguments>" >&2
  exit 2
fi

for attempt in 1 2 3; do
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

  if [[ "$attempt" -eq 3 ]]; then
    echo "ERROR: Dependency/network failure persisted after 3 attempts." >&2
    rm -f "$LOG_FILE"
    exit "$status"
  fi

  echo "Detected a transient dependency/network failure; retrying (${attempt}/3) with refreshed dependencies..." >&2
  sleep $((attempt * 10))
done
