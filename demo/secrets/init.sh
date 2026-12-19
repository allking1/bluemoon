#!/bin/sh
set -eu

DB_DIR="/secrets-db"
APP_DIR="/secrets-app"

mkdir -p "$DB_DIR" "$APP_DIR"
chmod 0755 "$DB_DIR" "$APP_DIR"

gen_b64() {
    head -c "$1" /dev/urandom | base64 | tr -d '\r\n'
}

gen_demo_password() {
    # 12 ký tự chữ + số, bỏ 0/O/1/l/I để dễ đọc và gõ khi demo.
    LC_ALL=C tr -dc 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789' < /dev/urandom | head -c 12
}

write_secret() {
    path="$1"
    value="$2"
    tmp="${path}.tmp.$$"
    printf '%s' "$value" > "$tmp"
    chmod 0444 "$tmp"
    mv "$tmp" "$path"
}

if [ ! -s "$DB_DIR/db_root_password" ]; then
    write_secret "$DB_DIR/db_root_password" "$(gen_b64 24)"
fi

if [ ! -s "$DB_DIR/db_password" ] && [ ! -s "$APP_DIR/db_password" ]; then
    db_pass="$(gen_b64 24)"
    write_secret "$DB_DIR/db_password" "$db_pass"
    write_secret "$APP_DIR/db_password" "$db_pass"
elif [ ! -s "$DB_DIR/db_password" ]; then
    write_secret "$DB_DIR/db_password" "$(cat "$APP_DIR/db_password")"
elif [ ! -s "$APP_DIR/db_password" ]; then
    write_secret "$APP_DIR/db_password" "$(cat "$DB_DIR/db_password")"
fi

if [ ! -s "$APP_DIR/jwt_secret" ]; then
    write_secret "$APP_DIR/jwt_secret" "$(gen_b64 48)"
fi

if [ ! -s "$APP_DIR/demo_password" ]; then
    if [ -n "${DEMO_PASSWORD:-}" ]; then
        pw_len="$(printf '%s' "$DEMO_PASSWORD" | wc -c | tr -d ' ')"
        if [ "$pw_len" -lt 6 ] || [ "$pw_len" -gt 20 ]; then
            echo "ERROR: DEMO_PASSWORD phải có độ dài từ 6 đến 20 ký tự (hiện có ${pw_len})." >&2
            exit 1
        fi
        write_secret "$APP_DIR/demo_password" "$DEMO_PASSWORD"
    else
        write_secret "$APP_DIR/demo_password" "$(gen_demo_password)"
    fi
fi

chmod 0444 "$DB_DIR/db_root_password" "$DB_DIR/db_password" \
           "$APP_DIR/db_password" "$APP_DIR/jwt_secret" "$APP_DIR/demo_password"

echo "Demo secrets ready."
