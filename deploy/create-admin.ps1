# Tạo tài khoản ADMIN đầu tiên cho bản deploy, bản cho Windows (PowerShell 5.1 hoặc 7).
# CHƯA HOÀN THIỆN, CHƯA THỬ TRÊN WINDOWS. Thành viên dùng Windows kiểm tra và sửa giúp.
# Đã thử bằng PowerShell 7 trong container Linux: tạo tài khoản, băm mật khẩu và đăng nhập được;
# báo lỗi đúng khi username trùng, mật khẩu ngắn hoặc nhập lại không khớp.
# Lỗi còn mở: họ tên có dấu (vd 'Nguyễn') bị lưu sai byte khi nhập qua terminal Linux. Chưa rõ
# Windows (Read-Host dùng ReadConsoleW) có bị không. Trong lúc chờ, có thể nhập họ tên không dấu
# rồi sửa lại trong màn Hồ sơ cư dân, hoặc dùng create-admin.sh (Git Bash/WSL).
#
# Cùng chức năng với create-admin.sh: backend chưa có cơ chế bootstrap admin, còn tài khoản
# tự đăng ký chỉ ở trạng thái chờ duyệt. Hỏi username, họ tên, mật khẩu khi chạy; mật khẩu
# không nằm trong file hay dòng lệnh. Từ chối nếu username đã tồn tại.
#
# Chạy trong thư mục deploy, sau khi backend đã khởi động xong:
#   powershell -ExecutionPolicy Bypass -File .\create-admin.ps1
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
# Gửi dữ liệu sang docker bằng UTF-8 (Windows PowerShell 5.1 mặc định dùng ASCII).
$OutputEncoding = New-Object System.Text.UTF8Encoding $false

function Fail([string]$Message) {
    Write-Host $Message -ForegroundColor Red
    exit 1
}

if (-not (Test-Path -LiteralPath '.env')) { Fail 'Thiếu deploy\.env (sao chép từ .env.example).' }
$envValues = @{}
foreach ($line in Get-Content -LiteralPath '.env' -Encoding UTF8) {
    if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=(.*)$') { $envValues[$Matches[1]] = $Matches[2].Trim() }
}
$rootPassword = $envValues['DB_ROOT_PASSWORD']
if (-not $rootPassword) { Fail 'Thiếu DB_ROOT_PASSWORD trong deploy\.env.' }
$webHost = if ($envValues['WEB_HOST']) { $envValues['WEB_HOST'] } else { 'bluemoon.local' }

# Chạy SQL qua stdin (toàn ký tự ASCII vì mọi giá trị người dùng nhập đều được mã hóa hex).
function Invoke-Sql([string]$Sql) {
    $output = $Sql | docker compose exec -T -e "MYSQL_PWD=$rootPassword" db mysql -uroot -N --default-character-set=utf8mb4 bluemoon
    if ($LASTEXITCODE -ne 0) { throw "mysql trả mã lỗi $LASTEXITCODE" }
    return ($output | Out-String).Trim()
}
function ConvertTo-Hex([string]$Text) {
    return ([BitConverter]::ToString([Text.Encoding]::UTF8.GetBytes($Text))).Replace('-', '')
}
function Read-Secret([string]$Prompt) {
    $secure = Read-Host -Prompt $Prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}

try { $hasRole = Invoke-Sql "SELECT COUNT(*) FROM app_role WHERE role_code = 'ADMIN';" } catch { $hasRole = '0' }
if ($hasRole -ne '1') { Fail 'Chưa có bảng/vai trò. Hãy chờ backend khởi động xong (docker compose logs -f backend) rồi chạy lại.' }

$username = Read-Host -Prompt 'Username (3-64 ký tự: chữ, số, . _ -)'
if ($username -cnotmatch '^[A-Za-z0-9._-]{3,64}$') { Fail 'Username không hợp lệ.' }
$fullName = (Read-Host -Prompt 'Họ và tên').Trim()
if ($fullName.Length -lt 1 -or $fullName.Length -gt 200) { Fail 'Họ tên bắt buộc, tối đa 200 ký tự.' }
$password = Read-Secret 'Mật khẩu (10-20 ký tự)'
if ($password.Length -lt 10 -or $password.Length -gt 20) { Fail 'Mật khẩu phải từ 10 đến 20 ký tự.' }
if ($password -cne (Read-Secret 'Nhập lại mật khẩu')) { Fail 'Hai lần nhập không khớp.' }

$exists = Invoke-Sql "SELECT COUNT(*) FROM user_account WHERE username = CONVERT(X'$(ConvertTo-Hex $username)' USING utf8mb4);"
if ($exists -ne '0') { Fail 'Username đã tồn tại; script không ghi đè tài khoản có sẵn.' }

# BCrypt (cost 10) tính trong container httpd; mật khẩu đi qua stdin. PowerShell thêm xuống dòng
# khi pipe nên bỏ CR/LF trước khi đưa cho htpasswd. Tên "x" chỉ để htpasswd có đối số, bỏ đi sau.
$hashLine = ($password | docker run --rm -i httpd:2.4-alpine sh -c "tr -d '\r\n' | htpasswd -niBC 10 x" | Out-String).Trim()
$password = $null
if ($LASTEXITCODE -ne 0 -or $hashLine -notmatch '^x:(\$2[aby]\$\d\d\$\S+)$') { Fail 'Không tạo được hash BCrypt.' }
$hash = $Matches[1]

$sql = @"
SET @username = CONVERT(X'$(ConvertTo-Hex $username)' USING utf8mb4);
SET @full_name = CONVERT(X'$(ConvertTo-Hex $fullName)' USING utf8mb4);
SET @hash = CONVERT(X'$(ConvertTo-Hex $hash)' USING utf8mb4);
START TRANSACTION;
INSERT INTO person (full_name, created_at) VALUES (@full_name, UTC_TIMESTAMP(6));
SET @pid = LAST_INSERT_ID();
INSERT INTO user_account (person_id, username, password, status, created_at)
VALUES (@pid, @username, @hash, 'ACTIVE', UTC_TIMESTAMP(6));
SET @aid = LAST_INSERT_ID();
INSERT INTO user_role (account_id, role_id, assigned_by_account_id, assigned_at)
SELECT @aid, role_id, NULL, UTC_TIMESTAMP(6) FROM app_role WHERE role_code = 'ADMIN';
COMMIT;
"@
Invoke-Sql $sql | Out-Null

Write-Host "Đã tạo tài khoản ADMIN '$username'. Đăng nhập tại http://$webHost rồi đổi mật khẩu nếu cần." -ForegroundColor Green
