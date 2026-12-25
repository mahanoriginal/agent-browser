#!/bin/sh
set -e

APP_HOME=$( cd "${APP_HOME:-./}" && pwd -P )
CLASSPATH=$APP_HOME/gradle/wrapper/gradle-wrapper.jar

if [ ! -f "$CLASSPATH" ]; then
    echo "gradle/wrapper/gradle-wrapper.jar not found. Attempting to generate via system gradle..."
    if command -v gradle >/dev/null 2>&1; then
        gradle wrapper --gradle-version 8.9
    else
        echo "ERROR: gradle-wrapper.jar is missing and 'gradle' is not installed on PATH." >&2
        echo "Install Gradle 8.9+ and run: gradle wrapper --gradle-version 8.9" >&2
        exit 1
    fi
fi

if [ -n "$JAVA_HOME" ] ; then
    JAVACMD=$JAVA_HOME/bin/java
else
    JAVACMD=java
fi

exec "$JAVACMD" -Xmx64m -Xms64m \
    "-Dorg.gradle.appname=gradlew" \
    -classpath "$CLASSPATH" \
    org.gradle.wrapper.GradleWrapperMain \
    "$@"
