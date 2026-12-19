#!/usr/bin/env bash
# Tạo tài khoản ADMIN đầu tiên cho bản deploy (backend chưa có cơ chế bootstrap admin;
# tài khoản tự đăng ký chỉ ở trạng thái chờ duyệt và cần ADMIN duyệt).
# Hỏi username, họ tên, mật khẩu khi chạy; mật khẩu không nằm trong file hay dòng lệnh.
# Chạy sau khi backend đã khởi động xong (Flyway đã tạo bảng). Từ chối nếu username đã tồn tại.
set -euo pipefail
cd "$(dirname "$0")"

[ -f .env ] || { echo "Thiếu deploy/.env (sao chép từ .env.example)." >&2; exit 1; }
set -a; . ./.env; set +a
: "${DB_ROOT_PASSWORD:?Thiếu DB_ROOT_PASSWORD trong deploy/.env}"

mysql_db() {
  docker compose exec -T -e MYSQL_PWD="$DB_ROOT_PASSWORD" db mysql -uroot --default-character-set=utf8mb4 bluemoon "$@"
}
# Truy vấn một dòng: không cho docker đọc stdin của script (nơi chứa các câu trả lời).
mysql_query() { mysql_db -N -e "$1" </dev/null; }
hex() { printf '%s' "$1" | od -An -tx1 | tr -d ' \n'; }

if ! mysql_query "SELECT 1 FROM app_role WHERE role_code = 'ADMIN'" 2>/dev/null | grep -q 1; then
  echo "Chưa có bảng/vai trò. Hãy chờ backend khởi động xong (docker compose logs -f backend) rồi chạy lại." >&2
  exit 1
fi

read -r -p "Username (3-64 ký tự: chữ, số, . _ -): " username
[[ "$username" =~ ^[A-Za-z0-9._-]{3,64}$ ]] || { echo "Username không hợp lệ." >&2; exit 1; }
read -r -p "Họ và tên: " full_name
[ -n "$full_name" ] && [ "${#full_name}" -le 200 ] || { echo "Họ tên bắt buộc, tối đa 200 ký tự." >&2; exit 1; }
read -r -s -p "Mật khẩu (10-20 ký tự): " password; echo
[ "${#password}" -ge 10 ] && [ "${#password}" -le 20 ] || { echo "Mật khẩu phải từ 10 đến 20 ký tự." >&2; exit 1; }
read -r -s -p "Nhập lại mật khẩu: " password2; echo
[ "$password" = "$password2" ] || { echo "Hai lần nhập không khớp." >&2; exit 1; }

if [ "$(mysql_query "SELECT COUNT(*) FROM user_account WHERE username = CONVERT(X'$(hex "$username")' USING utf8mb4)")" != "0" ]; then
  echo "Username đã tồn tại; script không ghi đè tài khoản có sẵn." >&2
  exit 1
fi

# BCrypt (cost 10) tính trong container httpd; mật khẩu đi qua stdin.
hash="$(printf '%s' "$password" | docker run --rm -i httpd:2.4-alpine htpasswd -niBC 10 "" | tr -d ':\r\n')"
unset password password2
case "$hash" in
  '$2'?'$'*) ;;
  *) echo "Không tạo được hash BCrypt." >&2; exit 1 ;;
esac

mysql_db <<SQL
SET @username = CONVERT(X'$(hex "$username")' USING utf8mb4);
SET @full_name = CONVERT(X'$(hex "$full_name")' USING utf8mb4);
SET @hash = CONVERT(X'$(hex "$hash")' USING utf8mb4);
START TRANSACTION;
INSERT INTO person (full_name, created_at) VALUES (@full_name, UTC_TIMESTAMP(6));
SET @pid = LAST_INSERT_ID();
INSERT INTO user_account (person_id, username, password, status, created_at)
VALUES (@pid, @username, @hash, 'ACTIVE', UTC_TIMESTAMP(6));
SET @aid = LAST_INSERT_ID();
INSERT INTO user_role (account_id, role_id, assigned_by_account_id, assigned_at)
SELECT @aid, role_id, NULL, UTC_TIMESTAMP(6) FROM app_role WHERE role_code = 'ADMIN';
COMMIT;
SQL

echo "Đã tạo tài khoản ADMIN '$username'. Đăng nhập tại http://${WEB_HOST:-bluemoon.local} rồi đổi mật khẩu nếu cần."
