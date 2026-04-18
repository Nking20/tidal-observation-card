#!/usr/bin/env sh

# -------------------------------------------------------------------------------
# Gradle Wrapper start-up script
#
# This script is a lightweight wrapper around the official Gradle wrapper.  It
# ensures that a usable copy of gradle-wrapper.jar is present before invoking
# it.  If the jar is missing or suspiciously small, the script will download a
# fresh copy from the Gradle GitHub repository on the fly using curl or wget.
#
# Note: this script only downloads the wrapper JAR.  The actual Gradle
# distribution is downloaded by the wrapper itself on first use, based on
# `distributionUrl` defined in gradle/wrapper/gradle-wrapper.properties.
# -------------------------------------------------------------------------------

# Resolve the directory containing this script.  This allows us to locate
# gradle/wrapper/gradle-wrapper.jar relative to the script location even when
# invoked via symlink.
APP_HOME="$(cd "$(dirname "$0")" && pwd)"

# Path to the wrapper JAR.  The jar will be downloaded if it does not exist
# or appears truncated (less than 10k in size).
WRAPPER_JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"

# Download the wrapper JAR if it is missing or looks incomplete.  A typical
# gradle-wrapper.jar is around 50–70 KB.  An empty placeholder would be much
# smaller, so we use a threshold of 10 kB.
if [ ! -f "$WRAPPER_JAR" ] || [ "$(wc -c < "$WRAPPER_JAR" 2>/dev/null || echo 0)" -lt 10000 ]; then
  echo "Downloading Gradle wrapper jar..."
  mkdir -p "$(dirname "$WRAPPER_JAR")"
  # Prefer curl if available, fall back to wget.  Use -L to follow redirects.
  DOWNLOAD_URL="https://raw.githubusercontent.com/gradle/gradle/master/gradle/wrapper/gradle-wrapper.jar"
  if command -v curl >/dev/null 2>&1; then
    curl -fsSL "$DOWNLOAD_URL" -o "$WRAPPER_JAR" || {
      echo "Failed to download gradle-wrapper.jar via curl" >&2
      exit 1
    }
  elif command -v wget >/dev/null 2>&1; then
    wget -qO "$WRAPPER_JAR" "$DOWNLOAD_URL" || {
      echo "Failed to download gradle-wrapper.jar via wget" >&2
      exit 1
    }
  else
    echo "Neither curl nor wget is available to download gradle-wrapper.jar" >&2
    exit 1
  fi
fi

# Determine Java command to use.  Fallback to `java` on PATH if JAVA_HOME is not set.
if [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  JAVACMD="$JAVA_HOME/bin/java"
else
  JAVACMD=java
fi

# Verify that Java is available.
if ! command -v "$JAVACMD" >/dev/null 2>&1; then
  echo "ERROR: Java executable not found.  Please set JAVA_HOME or ensure 'java' is in your PATH." >&2
  exit 1
fi

# Pass through all arguments to the wrapper.  Use -Dorg.gradle.appname for the app name.
exec "$JAVACMD" -Dorg.gradle.appname="gradlew" -jar "$WRAPPER_JAR" "$@"