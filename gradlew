#!/bin/sh
#
# Gradle start up script for UN*X (Gradle 8.7)
#
APP_HOME=$( cd -P "${0%/*}" > /dev/null && pwd -P ) || exit
CLASSPATH=$APP_HOME/gradle/wrapper/gradle-wrapper.jar

if [ ! -f "$CLASSPATH" ]; then
    echo "gradle-wrapper.jar not found at $CLASSPATH"
    if command -v gradle >/dev/null 2>&1; then
        echo "Generating gradle-wrapper.jar using local gradle..."
        (cd "$APP_HOME" && gradle wrapper --gradle-version 8.7) || exit 1
    elif command -v curl >/dev/null 2>&1; then
        echo "Downloading gradle-wrapper.jar for Gradle 8.7..."
        mkdir -p "$APP_HOME/gradle/wrapper"
        curl -fSL "https://raw.githubusercontent.com/gradle/gradle/v8.7.0/gradle/wrapper/gradle-wrapper.jar" -o "$CLASSPATH" || exit 1
    else
        echo "ERROR: gradle-wrapper.jar missing and neither 'gradle' nor 'curl' is available." >&2
        exit 1
    fi
fi

if [ -n "$JAVA_HOME" ]; then
    JAVACMD="$JAVA_HOME/bin/java"
else
    JAVACMD="java"
fi

exec "$JAVACMD" -classpath "$CLASSPATH" org.gradle.wrapper.GradleWrapperMain "$@"
