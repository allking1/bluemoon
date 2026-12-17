#!/usr/bin/env bash
# CHỈ DÙNG CHO DEV: tạo hoặc đặt lại 4 tài khoản ACTIVE trong DB container dev:
#   dev_admin (ADMIN), dev_manager (MANAGER), dev_accountant (ACCOUNTANT), dev_resident (USER).
# Mật khẩu lấy từ DEV_SEED_PASSWORD trong dev/.env (đã gitignore). Script không chứa mật khẩu
# hay hash nào (docs/development.md: không hardcode password trong source).
# Chạy sau khi backend đã khởi động xong (Flyway đã tạo bảng).
set -euo pipefail
cd "$(dirname "$0")"

set -a; . ./.env; set +a
: "${DEV_SEED_PASSWORD:?Thiếu DEV_SEED_PASSWORD trong dev/.env}"
: "${DB_ROOT_PASSWORD:?Thiếu DB_ROOT_PASSWORD trong dev/.env}"

mysql_db() {
  docker compose exec -T -e MYSQL_PWD="$DB_ROOT_PASSWORD" db mysql -uroot --default-character-set=utf8mb4 bluemoon "$@"
}

if ! mysql_db -N -e "SELECT 1 FROM user_account LIMIT 1" >/dev/null 2>&1; then
  echo "Bảng user_account chưa có. Hãy chờ backend khởi động xong (docker compose logs -f backend) rồi chạy lại." >&2
  exit 1
fi

# Hash BCrypt tính lúc chạy; mật khẩu đi qua stdin, không nằm trên dòng lệnh.
hash="$(printf '%s' "$DEV_SEED_PASSWORD" | docker run --rm -i httpd:2.4-alpine htpasswd -niBC 10 "" | tr -d ':\r\n')"
case "$hash" in
  '$2'?'$'*) ;;
  *) echo "Không tạo được hash BCrypt." >&2; exit 1 ;;
esac

seed_account() { # username, full_name, role_code
  cat <<SQL
INSERT INTO person (full_name, created_at)
SELECT '$2', UTC_TIMESTAMP(6) FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM user_account WHERE username = '$1');
SET @pid = IF(ROW_COUNT() > 0, LAST_INSERT_ID(), NULL);
INSERT INTO user_account (person_id, username, password, status, created_at)
SELECT @pid, '$1', @hash, 'ACTIVE', UTC_TIMESTAMP(6) FROM DUAL WHERE @pid IS NOT NULL;
UPDATE user_account
SET password = @hash, failed_login_count = 0, locked_until = NULL,
    credentials_version = credentials_version + 1
WHERE username = '$1' AND @pid IS NULL;
INSERT IGNORE INTO user_role (account_id, role_id, assigned_by_account_id, assigned_at)
SELECT a.account_id, r.role_id, NULL, UTC_TIMESTAMP(6)
FROM user_account a JOIN app_role r ON r.role_code = '$3'
WHERE a.username = '$1';
SQL
}

{
  printf "SET @hash = '%s';\n" "$hash"
  echo "START TRANSACTION;"
  seed_account dev_admin      'Dev Quản trị'  ADMIN
  seed_account dev_manager    'Dev Ban quản lý' MANAGER
  seed_account dev_accountant 'Dev Kế toán'   ACCOUNTANT
  seed_account dev_resident   'Dev Cư dân'    USER
  echo "COMMIT;"
} | mysql_db

mysql_db -t -e "
SELECT a.username, a.status, GROUP_CONCAT(r.role_code) AS roles, p.full_name
FROM user_account a
LEFT JOIN user_role ur ON ur.account_id = a.account_id
LEFT JOIN app_role r ON r.role_id = ur.role_id
LEFT JOIN person p ON p.person_id = a.person_id
WHERE a.username IN ('dev_admin', 'dev_manager', 'dev_accountant', 'dev_resident')
GROUP BY a.account_id, a.username, a.status, p.full_name;"
echo "Xong. Đăng nhập bằng các username trên với DEV_SEED_PASSWORD trong dev/.env."
