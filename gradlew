#!/usr/bin/env sh
# ZapDroid Gradle bootstrap.
# If gradle-wrapper.jar is not checked in (source-only release), download it once
# from the official Gradle distribution or fall back to a system Gradle install.
set -e
APP_HOME=$(cd "$(dirname "$0")" && pwd)
JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
if [ ! -f "$JAR" ]; then
  if command -v gradle >/dev/null 2>&1; then
    exec gradle "$@"
  fi
  echo "Downloading gradle-wrapper.jar from Gradle 9.3.1 ..." >&2
  curl -fsSL "https://raw.githubusercontent.com/gradle/gradle/v9.3.1/gradle/wrapper/gradle-wrapper.jar" -o "$JAR"
fi
exec java -classpath "$JAR" org.gradle.wrapper.GradleWrapperMain "$@"
