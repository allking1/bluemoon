#!/bin/sh
set -eu

if [ -n "${JWT_SECRET_FILE:-}" ]; then
    if [ ! -r "$JWT_SECRET_FILE" ]; then
        echo "ERROR: Cannot read JWT_SECRET_FILE: $JWT_SECRET_FILE" >&2
        exit 1
    fi
    JWT_SECRET="$(tr -d '\r\n' < "$JWT_SECRET_FILE")"
    export JWT_SECRET
fi

if [ -n "${SPRING_DATASOURCE_PASSWORD_FILE:-}" ]; then
    if [ ! -r "$SPRING_DATASOURCE_PASSWORD_FILE" ]; then
        echo "ERROR: Cannot read SPRING_DATASOURCE_PASSWORD_FILE: $SPRING_DATASOURCE_PASSWORD_FILE" >&2
        exit 1
    fi
    SPRING_DATASOURCE_PASSWORD="$(tr -d '\r\n' < "$SPRING_DATASOURCE_PASSWORD_FILE")"
    export SPRING_DATASOURCE_PASSWORD
fi

exec java ${JAVA_OPTS:-} -jar /app/app.jar
