#!/usr/bin/env sh
# Small, checksum-pinned bootstrap for the official Gradle 9.3.1 Wrapper JAR.
# The JAR is fetched lazily because it was absent from the supplied source archive.
set -eu

BOOTSTRAP_ONLY=false
if [ "${1:-}" = "--bootstrap-only" ]; then
  BOOTSTRAP_ONLY=true
  shift
fi

APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
WRAPPER_DIR="$APP_HOME/gradle/wrapper"
WRAPPER_JAR="$WRAPPER_DIR/gradle-wrapper.jar"
WRAPPER_URL="https://raw.githubusercontent.com/gradle/gradle/v9.3.1/gradle/wrapper/gradle-wrapper.jar"
EXPECTED_SHA256="b3a875ddc1f044746e1b1a55f645584505f4a10438c1afea9f15e92a7c42ec13"

if [ ! -f "$WRAPPER_JAR" ]; then
  mkdir -p "$WRAPPER_DIR"
  TMP_JAR="$WRAPPER_JAR.tmp.$$"
  trap 'rm -f "$TMP_JAR"' EXIT HUP INT TERM
  if command -v curl >/dev/null 2>&1; then
    curl --fail --silent --show-error --location --retry 3 "$WRAPPER_URL" --output "$TMP_JAR"
  elif command -v wget >/dev/null 2>&1; then
    wget --tries=3 --output-document="$TMP_JAR" "$WRAPPER_URL"
  else
    echo "ERROR: curl or wget is required to bootstrap the Gradle Wrapper JAR." >&2
    exit 1
  fi
  if command -v sha256sum >/dev/null 2>&1; then
    ACTUAL_SHA256=$(sha256sum "$TMP_JAR" | awk '{print $1}')
  elif command -v shasum >/dev/null 2>&1; then
    ACTUAL_SHA256=$(shasum -a 256 "$TMP_JAR" | awk '{print $1}')
  else
    echo "ERROR: sha256sum or shasum is required to verify the Gradle Wrapper JAR." >&2
    exit 1
  fi
  if [ "$ACTUAL_SHA256" != "$EXPECTED_SHA256" ]; then
    echo "ERROR: Gradle Wrapper JAR checksum mismatch; refusing to execute it." >&2
    exit 1
  fi
  mv "$TMP_JAR" "$WRAPPER_JAR"
  trap - EXIT HUP INT TERM
fi

if command -v sha256sum >/dev/null 2>&1; then
  ACTUAL_SHA256=$(sha256sum "$WRAPPER_JAR" | awk '{print $1}')
elif command -v shasum >/dev/null 2>&1; then
  ACTUAL_SHA256=$(shasum -a 256 "$WRAPPER_JAR" | awk '{print $1}')
else
  echo "ERROR: sha256sum or shasum is required to verify the Gradle Wrapper JAR." >&2
  exit 1
fi
if [ "$ACTUAL_SHA256" != "$EXPECTED_SHA256" ]; then
  echo "ERROR: Gradle Wrapper JAR checksum mismatch; refusing to execute it." >&2
  exit 1
fi

if [ "$BOOTSTRAP_ONLY" = true ]; then
  echo "Gradle Wrapper JAR is present and checksum-verified."
  exit 0
fi

if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  JAVA_EXE="$JAVA_HOME/bin/java"
else
  JAVA_EXE=$(command -v java || true)
fi
if [ -z "$JAVA_EXE" ]; then
  echo "ERROR: Java was not found. Install JDK 17 or newer and set JAVA_HOME." >&2
  exit 1
fi

# Intentional word splitting matches the Gradle launcher's JAVA_OPTS/GRADLE_OPTS behavior.
# shellcheck disable=SC2086
exec "$JAVA_EXE" ${JAVA_OPTS:-} ${GRADLE_OPTS:-} \
  -Dorg.gradle.appname=gradlew \
  -classpath "$WRAPPER_JAR" \
  org.gradle.wrapper.GradleWrapperMain "$@"
