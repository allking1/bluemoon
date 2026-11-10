 Identity: database và thiết kế xác thực cho Sprint 1

Ngày rà soát: 2026-10-23. **Thiết kế để bàn giao/review, chưa triển khai backend.**
Đã chốt Sprint 1 có đăng nhập/xác thực, access JWT và refresh token (`BR-R14`).
Database Identity đề xuất gồm **7 bảng: 6 bảng cũ + refresh_token**; không cần
bảng căn/hộ/hóa đơn. Sáu bảng cũ không thay cột hoặc ràng buộc.

SQL đầy đủ cho Sprint 1: [MySQL](identity/schema.mysql.sql) hoặc
[SQL Server Express](identity/schema.sqlserver.sql), hướng dẫn ở
[Identity README](identity/README.md). Không chạy trên database đang dùng;
đây không phải migration tương thích backend cũ. [Schema tổng](schema.sql)
vẫn là core 20 bảng, chưa gộp refresh_token; ghép toàn hệ thống sau này sẽ là
20 bảng core + 1 bảng kỹ thuật, không phải tạo PERSON/ACCOUNT lần thứ hai.

Đối chiếu mục 8 của
[luật đã chốt](../02_APPROVED_BUSINESS_RULES.md). Backend hiện có vẫn dùng thiết
kế cũ; tài liệu này không khẳng định Identity thu gọn đã được triển khai.

Đọc theo thứ tự: mục 1-2 tổng quan; mục 3-8 giải thích đủ 6 bảng nền tảng;
[mục 12](#12-refresh_token-bảng-kỹ-thuật-cho-sprint-1) giải thích bảng mới;
[mục 13](#13-access-jwt-và-refresh-token) giải thích token và lựa chọn kỹ thuật;
[mục 14](#14-các-luồng-xác-thực) giải thích các luồng;
[mục 15](#15-phạm-vi-và-nghiệm-thu-sprint-1) dùng giao việc và nghiệm thu.

## 1. Identity giải quyết việc gì?

Identity trả lời ba câu: **Ai đang đăng nhập? Tài khoản này đã được liên kết
với người thật nào? Tài khoản được làm những nhóm công việc nào?**

| Bảng | Ý nghĩa | Không phải là |
|---|---|---|
| `person` | Hồ sơ chuẩn của một người, dùng chung cho sở hữu, cư trú và tài khoản | Tài khoản hoặc role |
| `user_account` | Thông tin đăng nhập, trạng thái và liên kết PERSON đã đối chiếu | Hồ sơ cư trú/sở hữu |
| `app_role` | Danh mục bốn nhóm quyền | Quan hệ chủ nhà/chủ hộ/cư dân |
| `user_role` | Các role hiện được gán cho một account | Lịch sử đầy đủ mọi lần cấp/thu hồi quyền |
| `account_verification_request` | Đơn tự khai và kết quả ADMIN xét liên kết account với PERSON | Bằng chứng tự động cấp quyền khi biết mã căn |
| `refresh_token` | Hash và vòng đời từng refresh token, theo nhóm đăng nhập | Danh sách access JWT hoặc mật khẩu người dùng |
| `audit_log` | Nhật ký thao tác dùng chung, như duyệt tài khoản/đổi quyền/thu hồi | Bản sao token hoặc dữ liệu bí mật |

Có **5 bảng nghiệp vụ Identity + 1 bảng audit dùng chung + 1 bảng kỹ thuật
refresh token**. Tổng 7 bảng, 56 cột, 7 PK, 9 FK, 24 CHECK, 7 quy tắc UNIQUE,
7 index thường khai báo và 2 cột generated/computed. Chưa tính index tạo ngầm.
Tất cả FK nằm trong bộ này. Sơ đồ thể hiện quan hệ chính; hai FK metadata
người gán role/người duyệt được giải thích riêng ở mục 6-7 để hình dễ đọc.

![Identity Sprint 1](identity/erd.svg)

```mermaid
erDiagram
    PERSON |o--o| USER_ACCOUNT : verified_link
    USER_ACCOUNT ||--o{ USER_ROLE : receives
    APP_ROLE ||--o{ USER_ROLE : grants
    USER_ACCOUNT ||--o{ ACCOUNT_VERIFICATION_REQUEST : submits
    PERSON |o--o{ ACCOUNT_VERIFICATION_REQUEST : matched_person
    USER_ACCOUNT |o--o{ AUDIT_LOG : acts
    USER_ACCOUNT ||--o{ REFRESH_TOKEN : owns
```

Một account có nhiều token lịch sử và có thể có nhiều nhóm đăng nhập. Sơ đồ
không nói nhiều refresh token trong cùng một nhóm được dùng đồng thời.
ERD/SVG tổng cũ chưa có refresh_token; không dùng nó thay sơ đồ Sprint 1 này.

Một PERSON có thể chưa có account. Một account chưa xác minh được để
`person_id = NULL`. Một PERSON đã được liên kết chỉ có tối đa một account,
kể cả account đang DISABLED. Khi cư dân thành nhân viên, thêm role vào account
cũ, không tạo account thứ hai. Không suy ra người có account là chủ hay cư dân.

PERSON được MANAGER lập/quản lý khi ghi nhận người có liên quan đến chung cư;
không phải chỉ khi mua căn, cũng không tự tạo từ mọi đơn đăng ký. ADMIN chọn hồ
sơ đã đối chiếu khi duyệt; nếu chưa có hồ sơ thì cần bổ sung/đối chiếu, không
tự coi thông tin người dùng khai là PERSON đã xác minh.

## 2. CHECK và các ràng buộc khác dùng để làm gì?

| Thành phần | Database kiểm soát | Ví dụ trong Identity |
|---|---|---|
| Kiểu và độ dài | Miền lưu trữ của giá trị | BIGINT cho ID, VARCHAR(64) cho username |
| `NOT NULL` | Không được thiếu giá trị | `username` không được NULL; vẫn cần CHECK để chặn chuỗi rỗng |
| `PRIMARY KEY` (PK) | Định danh dòng, không NULL và không trùng | `person_id`; cặp `(account_id, role_id)` |
| `FOREIGN KEY` (FK) | ID tham chiếu phải tồn tại nếu không NULL | `user_account.person_id` trỏ PERSON có thật |
| `UNIQUE` (UK) | Không trùng một giá trị/cặp giá trị theo quy tắc so sánh | Không hai account cùng username |
| `CHECK` | Điều kiện hợp lệ trên dữ liệu của dòng đang ghi | ACTIVE thì bắt buộc có PERSON |
| `DEFAULT` | Giá trị khi INSERT bỏ qua cột tương ứng | `failed_login_count` ban đầu bằng 0, không tự tăng khi đăng nhập sai |
| Generated/computed column | Giá trị do DB tính, không phải dữ liệu client nhập | `pending_account_id` |
| Index thường | Hỗ trợ truy vấn, không tự cấp quyền hoặc chặn trùng | Hàng đợi yêu cầu theo status/ngày gửi |

Ví dụ điều kiện có sẵn trên account:

```sql
CHECK (status <> 'ACTIVE' OR person_id IS NOT NULL)
```

Đọc là: **nếu ACTIVE thì phải có PERSON**. Vì vậy ACTIVE + NULL bị chặn;
PENDING_VERIFICATION + NULL được chấp nhận. Điều kiện này không tự tìm PERSON,
không kiểm tra đơn APPROVED và không tự gán USER.

CHECK chặn biểu thức FALSE; NULL có thể làm biểu thức thành UNKNOWN nên không
thay thế NOT NULL. Các trường bắt buộc trong thiết kế kết hợp cả hai. Đây là
cơ chế tính toàn vẹn dữ liệu, không phải cơ chế xác thực/phân quyền.
[Microsoft: CHECK và UNIQUE](https://learn.microsoft.com/en-us/sql/relational-databases/tables/unique-constraints-and-check-constraints?view=sql-server-ver17).

**Cách đọc kiểu bên dưới:** dùng đúng kiểu trong DDL MySQL review. Khi viết
bản SQL Server tương ứng: AUTO_INCREMENT thành IDENTITY(1,1), chuỗi tiếng Việt
dùng NVARCHAR, DATETIME(6) thành DATETIME2(6), RESTRICT thành NO ACTION. Thời
điểm lưu theo quy ước UTC do backend cung cấp; cột thời gian không tự đổi múi giờ.

## 3. PERSON: một hồ sơ cho một người

### Thuộc tính

| Thuộc tính | Kiểu MySQL | Có thể NULL? | Ý nghĩa và cách dùng |
|---|---|---|---|
| `person_id` | BIGINT, tự tăng | Không | PK nội bộ; không dùng CCCD làm PK vì có thể chưa biết giấy tờ |
| `full_name` | VARCHAR(200) | Không | Họ tên hồ sơ; không dùng làm khóa duy nhất vì nhiều người trùng tên |
| `date_of_birth` | DATE | Có | Ngày sinh nếu đã có thông tin; không dùng ngày giả thay NULL |
| `gender` | VARCHAR(16) | Có | MALE/FEMALE/OTHER/UNSPECIFIED; NULL khi chưa ghi nhận |
| `identity_number` | VARCHAR(32) | Có | Số giấy tờ định danh nếu được cung cấp/đối chiếu; không trùng khi có giá trị |
| `phone_number` | VARCHAR(32) | Có | Liên hệ, không phải mặc nhiên tên đăng nhập hoặc số đã xác minh |
| `email` | VARCHAR(254) | Có | Liên hệ, không phải email đã xác minh; không UNIQUE |
| `version` | BIGINT, mặc định 0 | Không | Hỗ trợ optimistic locking khi sửa hồ sơ; backend/JPA phải tham gia kiểm tra và tăng version |
| `created_at` | DATETIME(6) | Không | Thời điểm lập hồ sơ; không có DEFAULT tự lấy giờ hiện tại |

### CHECK, khóa và index

| Tên ràng buộc | Kiểm tra gì? | Ví dụ bị chặn / giới hạn |
|---|---|---|
| `ck_person_name` | Độ dài tên sau TRIM > 0 | Chặn tên rỗng/chỉ dấu cách thông thường; không xác minh đây là tên thật |
| `ck_person_identity` | Giấy tờ NULL hoặc không rỗng sau TRIM | Chặn giấy tờ `''`; không kiểm tra định dạng, độ dài riêng của CCCD hay tính pháp lý |
| `ck_person_gender` | NULL hoặc thuộc bốn mã giới tính đã liệt kê | Chặn mã ngoài danh sách |
| `ck_person_version` | `version >= 0` | Chặn -1; không tự tăng version |
| `uq_person_identity` | Không trùng số giấy tờ đã có | Nhiều người chưa biết giấy tờ được NULL; không bảo đảm phát hiện cùng một người nếu cả hai hồ sơ đều chưa có giấy tờ |
| PK `person_id` | ID duy nhất, không NULL | ID không chứng minh danh tính đã đối chiếu |
| `ix_person_name` | Index trên họ tên | Hỗ trợ tra cứu; không cấm trùng tên, không bảo đảm mọi kiểu tìm kiếm đều dùng index |

Không có CHECK ngày sinh tương lai, email hay số điện thoại hợp lệ. Hai trường
liên hệ không UNIQUE vì có thể dùng chung. Backend chuẩn hóa chuỗi và đối chiếu
tránh hồ sơ trùng; không trả giấy tờ thô cho mọi USER hoặc ghi vào log.

## 4. USER_ACCOUNT: tài khoản đăng nhập

### Thuộc tính

| Thuộc tính | Kiểu MySQL | Có thể NULL? | Ý nghĩa và cách dùng |
|---|---|---|---|
| `account_id` | BIGINT, tự tăng | Không | PK tài khoản, khác `person_id` |
| `person_id` | BIGINT | Có | FK + UK tới PERSON; để NULL khi chưa đối chiếu, không nhận ID client khai làm liên kết đáng tin |
| `username` | VARCHAR(64) | Không | Tên đăng nhập duy nhất; collation hiện tại so sánh không phân biệt hoa thường/dấu |
| `password_hash` | VARCHAR(255) | Không | Kết quả bộ mã hóa mật khẩu một chiều của backend; không lưu mật khẩu gốc và không trả hash qua API |
| `status` | VARCHAR(24) | Không | PENDING_VERIFICATION, ACTIVE hoặc DISABLED |
| `failed_login_count` | INT, mặc định 0 | Không | Bộ đếm lần đăng nhập sai; backend cập nhật theo chính sách chưa chốt chi tiết |
| `locked_until` | DATETIME(6) | Có | Mốc hết khóa đăng nhập tạm thời; NULL nghĩa là không có mốc khóa tạm, không có nghĩa account ACTIVE |
| `credentials_version` | BIGINT, mặc định 0 | Không | Phiên bản dùng hỗ trợ vô hiệu hóa phiên khi đổi mật khẩu/quyền; backend phải đối chiếu phiên với phiên bản hiện hành |
| `version` | BIGINT, mặc định 0 | Không | Phiên bản chống ghi đè dữ liệu account; khác mục đích với credentials_version |
| `created_at` | DATETIME(6) | Không | Thời điểm tạo account do backend ghi |

### CHECK và khóa

| Tên ràng buộc | Kiểm tra gì? | Không tự làm gì? |
|---|---|---|
| `ck_account_username` | Username không rỗng sau TRIM | Không chốt tập ký tự được phép hoặc chuẩn hóa username |
| `ck_account_password` | Độ dài chuỗi hash > 0 | Không biết chuỗi có phải hash hợp lệ; MySQL hiện còn chấp nhận chuỗi chỉ gồm dấu cách |
| `ck_account_status` | Status thuộc ba mã quy định | Không chặn đổi ngược ACTIVE về PENDING_VERIFICATION hoặc xác định người được đổi |
| `ck_account_active_person` | ACTIVE bắt buộc có person_id | Không bảo đảm đã có đơn APPROVED, đã được ADMIN duyệt hoặc đã có role |
| `ck_account_versions` | failed_login_count, credentials_version và version đều >= 0 | Không tăng bộ đếm, khóa tài khoản hoặc thu hồi phiên |
| `uq_account_username` | Không hai account cùng username theo collation | Không tự trim/chuẩn hóa dữ liệu trước lưu |
| `uq_account_person` | Mỗi PERSON tối đa một account đã liên kết | Không tự liên kết tài khoản với PERSON; DISABLED vẫn giữ liên kết |
| `fk_account_person` | PERSON được tham chiếu phải tồn tại | Không chứng minh account thuộc đúng người đó |
| PK `account_id` | Định danh account duy nhất | Không thay object-level authorization |

Ba trạng thái có ý nghĩa khác khóa tạm: PENDING_VERIFICATION chưa được truy cập
dữ liệu cư dân/tài chính; ACTIVE được xét quyền theo role và bản ghi; DISABLED
bị vô hiệu hóa dù `locked_until` đã qua. Account chờ duyệt chỉ có thể sử dụng
các thao tác xác minh/tài khoản được backend cho phép, không tự có quyền USER.

Người dùng đã chọn access JWT + refresh token (`BR-R13`, `BR-R14`), không dùng
opaque access token/session_id. Đề xuất đưa credentials_version vào claim
`cv` rồi đối chiếu DB ở mỗi request; token cũ bị bác khi phiên bản tăng. Cột
này vẫn khác version optimistic locking. Cách kiểm tra có trạng thái server,
không hoàn toàn stateless. Bảng refresh_token được giải thích ở mục 12;
chưa có password-reset/OTP và không suy từ việc có DDL là đã có xác thực.

## 5. APP_ROLE: danh mục nhóm quyền

### Thuộc tính

| Thuộc tính | Kiểu MySQL | Có thể NULL? | Ý nghĩa và cách dùng |
|---|---|---|---|
| `role_id` | BIGINT, tự tăng | Không | PK để bảng nối tham chiếu |
| `role_code` | VARCHAR(24), ascii_bin | Không | Mã kỹ thuật ADMIN/MANAGER/ACCOUNTANT/USER, phân biệt hoa thường |
| `role_name` | VARCHAR(100) | Không | Tên hiển thị, không dùng để ra quyết định bảo mật |

| Tên ràng buộc | Tác dụng |
|---|---|
| `ck_role_code` | Chỉ cho phép bốn mã role trên; `OWNER` không hợp lệ |
| `uq_role_code` | Một mã role chỉ xuất hiện một lần |
| PK `role_id` | ID role duy nhất |

CHECK không tạo sẵn bốn dòng role, không định nghĩa quyền API và không tự gán
role. Schema hiện không có CHECK chặn `role_name` rỗng. Việc nhập danh mục role
và bootstrap ADMIN là bước triển khai được kiểm soát riêng, không có mật khẩu
hoặc account mẫu trong bộ review.

| Mã | Phạm vi đã chốt |
|---|---|
| ADMIN | Account, role, duyệt liên kết PERSON; không mặc nhiên toàn quyền nhân khẩu/tài chính |
| MANAGER | PERSON, căn, sở hữu, người chịu phí, hộ/cư trú, cấu hình giá và campaign |
| ACCOUNTANT | Lập/phát hành hóa đơn, ghi thu, VOID nhập nhầm, công nợ/báo cáo đúng nhiệm vụ |
| USER | Dữ liệu được phép của mình; invoice phải có billed_person_id đúng PERSON đã xác minh |

OWNER, HEAD và RESIDENT là quan hệ nghiệp vụ, không thêm role. Một account
vừa USER vừa ACCOUNTANT là hợp lệ; backend xét từng hành động và phạm vi bản ghi.

## 6. USER_ROLE: account đang có những role nào?

### Thuộc tính

| Thuộc tính | Kiểu MySQL | Có thể NULL? | Ý nghĩa và cách dùng |
|---|---|---|---|
| `account_id` | BIGINT | Không | Thành phần PK, FK tới account nhận role |
| `role_id` | BIGINT | Không | Thành phần PK, FK tới role được gán |
| `assigned_by_account_id` | BIGINT | Có | FK tới account thực hiện; NULL dành cho bootstrap/hệ thống được kiểm soát |
| `assigned_at` | DATETIME(6) | Không | Thời điểm gán role do backend ghi |

| Khóa/ràng buộc | Tác dụng và giới hạn |
|---|---|
| PK `(account_id, role_id)` | Không gán trùng một role cho một account; vẫn cho một account nhiều role |
| `fk_user_role_account` | Account nhận role phải tồn tại |
| `fk_user_role_role` | Role phải tồn tại |
| `fk_user_role_actor` | Người gán nếu có phải là account tồn tại; không bảo đảm người đó có quyền ADMIN |

**Bảng này không có CHECK.** Không cần thêm cột tự tăng vì cặp account-role đã
định danh quan hệ. Backend kiểm tra quyền gán/thu hồi, giữ giới hạn không tự sửa
quyền mình hoặc sửa account ADMIN qua luồng quản trị nhân viên, ghi audit và
vô hiệu hóa phiên khi quyền đổi. Không dùng client tự gửi role để được nâng quyền.

Bảng nối lưu quyền hiện tại; nếu thu hồi role thì lịch sử cần được ghi trong
audit cùng transaction. `assigned_at` một mình không lưu đầy đủ các lần thu hồi.

## 7. ACCOUNT_VERIFICATION_REQUEST: đơn xác minh

### Thuộc tính

| Thuộc tính | Kiểu MySQL | Có thể NULL? | Ý nghĩa và cách dùng |
|---|---|---|---|
| `request_id` | BIGINT, tự tăng | Không | PK của từng lần gửi đơn |
| `account_id` | BIGINT | Không | FK account gửi; backend lấy từ phiên, không tin account_id tùy ý của client |
| `claimed_full_name` | VARCHAR(200) | Không | Họ tên người dùng tự khai, không tự ghi đè PERSON |
| `claimed_unit_code` | VARCHAR(40) | Có | Mã căn tự khai hỗ trợ đối chiếu; cố ý không phải FK vì có thể khai sai |
| `status` | VARCHAR(16) | Không | PENDING, APPROVED hoặc REJECTED |
| `matched_person_id` | BIGINT | Có | PERSON do ADMIN đối chiếu chọn khi duyệt; khác dữ liệu tự khai |
| `evidence_ref` | VARCHAR(255) | Có | Tham chiếu bằng chứng/biên bản đã kiểm tra; không phải chức năng upload/OCR tự động |
| `review_reason` | VARCHAR(255) | Có | Lý do/kết luận xét duyệt; khi APPROVED hoặc REJECTED thì bắt buộc |
| `submitted_at` | DATETIME(6) | Không | Thời điểm gửi |
| `reviewed_at` | DATETIME(6) | Có | Thời điểm ADMIN ra quyết định, không trước submitted_at |
| `reviewed_by_account_id` | BIGINT | Có | Account đã xét; backend kiểm tra ADMIN, FK chỉ kiểm tra account tồn tại |
| `pending_account_id` | BIGINT, generated STORED | Do DB tính | Bằng account_id nếu PENDING, ngược lại NULL; phục vụ uniqueness trong bản MySQL, client không nhập |

### CHECK và khóa

| Tên ràng buộc | Kiểm tra gì? |
|---|---|
| `ck_verification_name` | Họ tên tự khai không rỗng sau TRIM |
| `ck_verification_status` | Status thuộc PENDING/APPROVED/REJECTED |
| `ck_verification_review` | Tổ hợp dữ liệu khớp trạng thái theo bảng bên dưới |
| `ck_verification_reason` | Nếu có lý do thì không được rỗng sau TRIM |
| `ck_verification_evidence` | Nếu có tham chiếu bằng chứng thì không được rỗng sau TRIM |
| `ck_verification_time` | reviewed_at NULL hoặc >= submitted_at |
| `uq_verification_pending` | Một account tối đa một đơn PENDING; vẫn giữ nhiều đơn đã xử lý |
| `fk_verification_account` | Account gửi phải tồn tại |
| `fk_verification_person` | matched_person_id nếu có phải là PERSON tồn tại |
| `fk_verification_reviewer` | Reviewer nếu có phải là account tồn tại, chưa kiểm tra role |
| PK `request_id` | Mỗi lần gửi đơn có ID riêng |
| `ix_verification_queue` | Index (status, submitted_at, request_id) hỗ trợ ADMIN lấy hàng đợi |
| `ix_verification_account` | Index (account_id, submitted_at) hỗ trợ xem lịch sử đơn |

Tác dụng cụ thể của `ck_verification_review`:

| Trường | PENDING | APPROVED | REJECTED |
|---|---|---|---|
| matched_person_id | Phải NULL | Bắt buộc có | Phải NULL |
| reviewed_at | Phải NULL | Bắt buộc có | Bắt buộc có |
| reviewed_by_account_id | Phải NULL | Bắt buộc có | Bắt buộc có |
| evidence_ref | Phải NULL | Bắt buộc có | Có thể NULL hoặc có giá trị |
| review_reason | Phải NULL | Bắt buộc có | Bắt buộc có |

Theo schema hiện tại, bằng chứng là metadata do người xét ghi: người gửi chưa
có trường upload bằng chứng trong đơn PENDING. Đây là giới hạn hiện có, không
tự bổ sung upload chỉ từ tên cột `evidence_ref`. `claimed_unit_code` chưa có
CHECK chặn chuỗi rỗng; backend cần chuẩn hóa dữ liệu tùy chọn về NULL.

Ví dụ cơ chế một đơn đang chờ: account A có đơn APPROVED cũ thì cột generated
của đơn cũ là NULL. A gửi đơn PENDING thì generated = ID của A. Gửi thêm một đơn
PENDING nữa sẽ trùng ID và bị UNIQUE chặn. **DB vẫn cho account ACTIVE gửi đơn
mới nếu chỉ nhìn các constraint này**; backend phải xét trạng thái và mục đích
gửi, không tự coi ví dụ uniqueness là luồng đã được cho phép.

Riêng SQL Server, nullable UNIQUE không có cùng hành vi với MySQL. Khi chuyển
DDL phải dùng unique index có filter cho identity_number/person_id không NULL,
và filter `status = N'PENDING'` trên account_id để giữ đúng ý nghĩa. Không dùng
UNIQUE thông thường trên pending_account_id rồi làm các đơn đã xử lý xung đột.
[Microsoft: unique index trên cột nullable](https://learn.microsoft.com/en-us/sql/relational-databases/tables/create-unique-constraints?view=sql-server-ver17).

## 8. AUDIT_LOG: nhật ký dùng chung hỗ trợ Identity

### Thuộc tính

| Thuộc tính | Kiểu MySQL | Có thể NULL? | Ý nghĩa và cách dùng |
|---|---|---|---|
| `audit_id` | BIGINT, tự tăng | Không | PK của sự kiện audit |
| `actor_account_id` | BIGINT | Có | Account thực hiện; NULL chỉ cho tác vụ hệ thống/bootstrap được kiểm soát |
| `action_code` | VARCHAR(64) | Không | Mã hành động; bộ mã chưa được CHECK liệt kê |
| `entity_type` | VARCHAR(64) | Không | Loại đối tượng được tác động |
| `entity_id` | BIGINT | Có | ID đối tượng nếu có; tham chiếu logic, không FK chung tới mọi bảng |
| `reason` | VARCHAR(255) | Không | Nội dung/lý do an toàn để tra cứu; không ghi mật khẩu hoặc giấy tờ thô |
| `occurred_at` | DATETIME(6) | Không | Thời điểm sự kiện do backend ghi |

| Tên ràng buộc/index | Tác dụng và giới hạn |
|---|---|
| `ck_audit_action` | action_code và entity_type đều không rỗng sau TRIM; chưa kiểm tra thuộc bộ mã hành động nào |
| `ck_audit_reason` | reason không rỗng sau TRIM; không tự phát hiện nội dung chứa bí mật |
| `fk_audit_actor` | Actor có giá trị phải tồn tại; không chứng minh actor được phép làm hành động |
| PK `audit_id` | Định danh sự kiện duy nhất |
| `ix_audit_entity` | Tra cứu theo loại/ID đối tượng và thời điểm |
| `ix_audit_actor_time` | Tra cứu theo người thực hiện và thời điểm |

Audit cần append-only qua luồng ứng dụng và quyền truy cập DB phù hợp. Các
CHECK trên **không tự cấm UPDATE/DELETE audit**. Duyệt đơn/đổi quyền và ghi audit
phải cùng transaction để không thành công nghiệp vụ nhưng thiếu nhật ký.

## 9. Luồng nghiệp vụ và ranh giới bảo mật

1. **Đăng ký:** backend tạo account PENDING_VERIFICATION, person_id NULL; kiểm
   tra dữ liệu và hash mật khẩu. Không nhận yêu cầu tự gán ADMIN/MANAGER/ACCOUNTANT.
2. **Gửi đơn:** tạo request PENDING cho account của phiên. Request đã commit
   nằm trong DB; ADMIN offline không làm mất đơn, mở lại vẫn lấy được hàng đợi.
3. **Đối chiếu:** ADMIN tra cứu PERSON đúng hồ sơ, không dựa tên/mã căn là đủ
   để tự động công nhận chủ nhà, cư dân hoặc quyền xem hóa đơn.
4. **Duyệt:** backend khóa/kiểm tra account, request và PERSON; request còn
   PENDING, account chưa liên kết trái phép hoặc bị vô hiệu hóa, PERSON chưa
   gắn account khác. Trong một transaction: liên kết PERSON, kích hoạt account,
   cấp USER, ghi kết quả APPROVED và audit. UNIQUE là lớp chặn trùng cuối cùng.
5. **Từ chối:** lưu REJECTED, reviewer, thời điểm và lý do; không liên kết
   PERSON/cấp quyền từ đơn đó. Không xóa đơn để giữ lịch sử.
6. **Dùng hệ thống:** backend kiểm tra account/phiên/role ở mỗi thao tác phù
   hợp; USER xem invoice chỉ khi verified person_id = invoice.billed_person_id.
   USER không được lấy PERSON ID khác từ query/body để mở quyền.
7. **Đổi quyền/khóa account:** chỉ qua luồng được phân quyền; cập nhật trạng
   thái/quyền, vô hiệu hóa phiên và audit. DISABLED không đồng nghĩa xóa PERSON,
   ownership, household hoặc hóa đơn lịch sử.

Đây là yêu cầu luồng của thiết kế review, không phải các trigger có sẵn trong
SQL. CHECK không kiểm tra phiên trước/sau và không bảo đảm APPROVED đồng bộ với
account.person_id. FK dùng RESTRICT không cascade xóa dữ liệu được tham chiếu,
nhưng cũng không phải lệnh cấm mọi DELETE trên mọi account/request.

Các mã trạng thái dạng chuỗi hiện dùng collation không phân biệt hoa thường:
CHECK theo IN không phải cơ chế ép dữ liệu viết hoa. Backend cần dùng enum/mã
chuẩn. Riêng role_code dùng ascii_bin nên phân biệt hoa thường ngay ở DB.

## 10. Nhận xét refine, chưa thay đổi DDL

**Nên giữ 5 bảng này** ở mức project hiện tại: tách đúng người/account/quyền và
đơn duyệt; không thêm bảng OWNER_ACCOUNT/RESIDENT_ACCOUNT hoặc bảng permission
động khi bốn role đã đủ. Hai cột version và credentials_version không trùng
chức năng.

**Đã xác nhận sau vòng hỏi đáp:** giữ person.version và user_account.version,
giữ credentials_version riêng; chưa đầu tư xử lý race condition nâng cao cho
project môn học. Việc giữ cột không đồng nghĩa đã có kiểm soát đồng thời trong
backend; FK/UNIQUE/CHECK và transaction cơ bản vẫn cần giữ. Xem BR-R11 trong
[luật đã chốt](../02_APPROVED_BUSINESS_RULES.md). Đề xuất bỏ person.version
trong trao đổi trước đó đã được rút lại, không có thay đổi DDL.

| Điểm cần refine | Đánh giá / bước tiếp theo, chưa áp dụng |
|---|---|
| role_name rỗng | Có thể bổ sung CHECK không rỗng sau TRIM; là đề xuất kỹ thuật, hiện chưa có |
| password_hash | Backend chỉ ghi kết quả encoder; có thể bổ sung CHECK không rỗng sau TRIM, nhưng CHECK vẫn không xác minh được hash |
| claimed_unit_code rỗng | Chuẩn hóa NULL ở backend; cân nhắc CHECK nếu muốn ràng buộc ngay DB |
| Một người nhiều hồ sơ khi thiếu giấy tờ | Quy trình MANAGER đối chiếu trước khi tạo; không dùng UNIQUE họ tên/ngày sinh để tự coi hai người là một |
| ACTIVE có PERSON nhưng thiếu role/đơn duyệt | Transaction và luồng tạo tài khoản được phân quyền; không quảng cáo CHECK hiện tại đã đủ |
| Người duyệt không có ADMIN / xét đơn lần hai | Backend kiểm tra quyền và trạng thái trong lock; FK/CHECK không làm thay |
| JWT, khóa đăng nhập và khôi phục mật khẩu | Đã chọn access JWT + refresh; mục 12-15 đề xuất database/luồng; TTL, dạng refresh, cookie/logout và ngưỡng khóa chưa được coi là đã duyệt |
| Bằng chứng do người gửi cung cấp | Hiện chưa có upload; nếu cần thì phải thiết kế thêm và duyệt, không sử dụng trái ý nghĩa evidence_ref hiện tại |

Sáu bảng nền tảng ở mục 3-8 không đổi. Mục 12 bổ sung thiết kế bảng kỹ thuật
refresh_token theo yêu cầu Sprint 1 mới; chưa đổi API/backend, không mở rộng
Property/Billing hoặc đổi hệ quản trị DB của backend.

## 11. Checklist để duyệt và kiểm thử sau này

- [ ] Hai người trùng tên vẫn có hai PERSON; giấy tờ giống nhau khi có giá trị bị chặn.
- [ ] Nhiều account pending cùng person_id NULL vẫn tạo được; hai account trỏ một PERSON bị chặn.
- [ ] ACTIVE + PERSON NULL bị chặn; ACTIVE + PERSON hợp lệ nhưng không role phải bị luồng ứng dụng phát hiện.
- [ ] Một account có USER và ACCOUNTANT; gán lại cùng role bị PK chặn.
- [ ] Một account không có hai đơn PENDING, nhưng có nhiều đơn đã xử lý.
- [ ] APPROVED thiếu PERSON/reviewer/bằng chứng/lý do hoặc thời gian trước ngày gửi bị chặn.
- [ ] Hai ADMIN đồng thời duyệt cùng đơn hoặc cùng PERSON không tạo hai liên kết.
- [ ] Giả account_id/person_id, role hoặc mã căn không vượt được quyền backend.
- [ ] ADMIN offline rồi online vẫn xem được đơn đã lưu.
- [ ] USER A không xem invoice của PERSON B; khóa/đổi quyền vô hiệu hóa phiên cũ.

Checklist này chưa phải kết quả chạy integration test cho Identity mới. Tài
liệu được đối chiếu thuộc tính/tên ràng buộc với DDL; static validation không
thay kiểm thử transaction, đăng nhập, phân quyền và concurrency bằng ứng dụng.

## 12. REFRESH_TOKEN: bảng kỹ thuật cho Sprint 1

### 12.1. Vì sao thêm đúng một bảng?

Access JWT là vé truy cập API ngắn hạn. Refresh token là bí mật dùng xin một
cặp token mới khi access token hết hạn, không dùng trực tiếp để đọc hóa đơn.
Để biết refresh token đã dùng, bị thu hồi hay bị dùng lại, backend cần lưu
vòng đời của nó. Đề xuất dùng chính MySQL đang có, không thêm Redis hoặc một
service xác thực riêng cho project môn học.

Không thêm bảng access_token, token_blacklist, auth_session hay bảng thiết bị.
Một bảng refresh_token đủ biểu diễn lịch sử rotation bằng family_id; không
cần bảng family riêng. Đây là đề xuất physical, không phải số bảng bắt buộc
cho mọi hệ thống JWT. Một lần đăng nhập mới tạo một family mới; refresh tiếp
nối giữ family. family_id không phải giấy phép truy cập API thay JWT.

### 12.2. Từng thuộc tính

| Thuộc tính | Kiểu MySQL | Có thể NULL? | Ý nghĩa và cách dùng |
|---|---|---|---|
| `refresh_token_id` | BIGINT, tự tăng | Không | PK nội bộ cho bản ghi/audit; không dùng riêng ID này để refresh hoặc xác thực |
| `account_id` | BIGINT | Không | FK tới account sở hữu token; không cần trỏ PERSON vì account pending còn chưa có PERSON |
| `family_id` | CHAR(36), ascii_bin | Không | UUID do backend tạo cho một nhóm đăng nhập; mọi token nối tiếp trong nhóm dùng cùng giá trị, không nhận nhóm mới do client tự chỉ định |
| `token_hash` | BINARY(32) | Không | 32 byte SHA-256 của refresh token; lưu bytes, không lưu chuỗi hex 64 ký tự hoặc token gốc; chỉ phục vụ đối chiếu token thật được gửi lên |
| `credentials_version` | BIGINT | Không | Snapshot phiên bản account tại lúc cấp; bắt buộc lấy từ DB, không DEFAULT 0 và không nhận giá trị client tự khai |
| `created_at` | DATETIME(6) | Không | Thời điểm cấp token này theo UTC; token sau rotation có thời điểm cấp riêng |
| `expires_at` | DATETIME(6) | Không | Hết hạn refresh; đề xuất dùng hạn tuyệt đối chung của family, không cộng thêm một kỳ sống mỗi lần refresh |
| `used_at` | DATETIME(6) | Có | Thời điểm token được dùng thành công để rotation; NULL là chưa dùng, không đồng nghĩa chắc chắn còn hợp lệ |
| `revoked_at` | DATETIME(6) | Có | Thời điểm thu hồi; NULL nghĩa là chưa ghi thu hồi, không tự phủ định việc hết hạn hoặc account bị khóa |
| `revoke_reason` | VARCHAR(64) | Có | Mã lý do do backend ghi khi thu hồi, ví dụ LOGOUT hoặc REUSE_DETECTED; không chứa token, mật khẩu hoặc giấy tờ cá nhân |
| `open_family_id` | CHAR(36), generated STORED | Do DB tính | Bằng family_id khi used_at và revoked_at đều NULL, ngược lại NULL; giúp chặn hai token chưa dùng/chưa thu hồi trong cùng family |

Giữ toàn bộ sáu bảng cũ: person/account vẫn có version; account vẫn có
credentials_version. Bảng token không cần version riêng trong đề xuất này:
luồng rotation được tuần tự hóa bằng transaction khóa account và kiểm tra lại
dòng token. Không được hiểu bỏ cột version ở đây là được bỏ transaction.

### 12.3. PK, FK, UNIQUE, CHECK và index

| Tên ràng buộc | Kiểm tra gì? | Giới hạn |
|---|---|---|
| PK `refresh_token_id` | ID bản ghi duy nhất, không NULL | Biết ID không chứng minh có refresh token |
| `fk_refresh_account` | Account phải tồn tại | Không chứng minh account ACTIVE hoặc cv còn khớp |
| `uq_refresh_hash` | Không trùng hash refresh token | Không tự sinh token ngẫu nhiên hoặc phát hiện dùng lại |
| `uq_refresh_open_family` | Tối đa một dòng chưa dùng/chưa thu hồi trong một family | Không xét expires_at, account status hoặc cv; không tự xoay vòng token |
| `ck_refresh_family` | family_id sau TRIM có độ dài 36 | Không xác minh cú pháp UUID hoặc việc cùng family thuộc cùng account |
| `ck_refresh_version` | credentials_version không âm | Không đối chiếu với account hiện tại |
| `ck_refresh_expiry` | expires_at lớn hơn created_at | Không tự từ chối truy vấn khi thời gian hiện tại đã qua expires_at |
| `ck_refresh_used` | used_at NULL hoặc nằm trong [created_at, expires_at) | Không chứng minh token đã được client hợp lệ sử dụng |
| `ck_refresh_revocation` | revoked_at và lý do cùng NULL hoặc cùng có; thời điểm thu hồi không trước lúc cấp | Không tự thu hồi các dòng khác cùng family/account |
| `ck_refresh_reason` | Lý do nếu có không được rỗng sau TRIM | Không giới hạn tập mã lý do hoặc tự lọc dữ liệu nhạy cảm |
| `ix_refresh_account_family` | Index (account_id, family_id, created_at) để lấy lịch sử/thu hồi theo account hoặc nhóm | Không cấp quyền đọc lịch sử nhóm khác |
| `ix_refresh_expiry` | Index expires_at phục vụ tra cứu/dọn dữ liệu hết hạn về sau | Không có job tự xóa và chưa chốt thời gian lưu giữ |

open_family_id không dùng NOW/CURRENT_TIMESTAMP. Một token hết hạn nhưng chưa
dùng/chưa thu hồi vẫn chiếm UNIQUE của family. Đó không phải lỗi: family đã
hết hạn không được hồi sinh; đăng nhập lại phải tạo UUID mới. Backend vẫn xét
thời gian hiện tại khi dùng token. Cơ chế generated được mô tả trong
[MySQL generated columns](https://dev.mysql.com/doc/refman/8.4/en/create-table-generated-columns.html).

SQL Server giữ cột computed open_family_id nhưng dùng unique index trên
family_id với filter `used_at IS NULL AND revoked_at IS NULL`, không unique
trực tiếp nullable computed column. Vì vậy nhiều token lịch sử được phép cùng
có computed NULL. Xem [Microsoft filtered indexes](https://learn.microsoft.com/en-us/sql/relational-databases/indexes/create-filtered-indexes?view=sql-server-ver17).

### 12.4. Trạng thái suy ra, không thêm cột status trùng lặp

| Trạng thái để hiển thị/kiểm tra | Điều kiện chính |
|---|---|
| Chưa dùng | used_at NULL; vẫn phải kiểm tra thu hồi, hết hạn, account/cv |
| Đã dùng | used_at có giá trị; không được dùng lại để xin token mới |
| Bị thu hồi | revoked_at có giá trị; không được refresh nữa |
| Hết hạn | now >= expires_at; DB không tự cập nhật dòng khi đồng hồ chạy |

Một dòng có thể vừa đã dùng vừa bị thu hồi khi cả family bị thu hồi sau đó.
Không xóa used_at để tái kích hoạt token. Backend không cho sửa account,
family, hash, cv hoặc ngày cấp/hạn của dòng đã phát hành; DDL không tự cấm
mọi UPDATE. Không cần parent/replaced_by FK: lịch sử V1 tra theo family và
created_at, chưa cần biểu diễn chính xác từng cạnh predecessor/successor.

Invariants nhiều dòng do backend giữ: family_id do server tạo và không tái
sử dụng; cùng family luôn cùng account, cv và expires_at; chỉ nối tiếp family
đang hợp lệ; token mới có bí mật/hash mới. DB chưa bảo đảm toàn bộ các điều
kiện này chỉ bằng PK/FK/CHECK.

## 13. Access JWT và refresh token

### 13.1. Đã chốt và đề xuất phải phân biệt

| Nội dung | Trạng thái |
|---|---|
| Sprint 1 có đăng nhập/xác thực, access token và refresh token | CONFIRMED, BR-R14 |
| Access token dùng JWT thay opaque access token/session_id | CONFIRMED, BR-R13 |
| Thêm đúng một bảng refresh_token như mục 12 | PROPOSED physical design theo phạm vi mới |
| Refresh là chuỗi ngẫu nhiên 32 byte, base64url, không phải JWT | PROPOSED để gọn; người dùng chưa chốt định dạng refresh |
| Access 15 phút, refresh/family tối đa 7 ngày tính từ login | PROPOSED tham số cấu hình, không phải luật đã duyệt hoặc DEFAULT SQL |
| Refresh xoay vòng một lần dùng; dùng lại thì thu hồi family | PROPOSED chính sách bảo mật của thiết kế |
| Logout hiện tại thu hồi family; logout tất cả tăng account cv | PROPOSED phạm vi thao tác, chưa tự triển khai API |
| Cookie/CSRF và kiểm tra DB cho access ở các mục dưới | PROPOSED triển khai cho web |

JWT có access và refresh không bắt buộc cả hai token cùng là JWT. Đề xuất
refresh ngẫu nhiên tránh thêm claims/chữ ký không cần thiết cho token mà server
đã phải tra DB. Nếu nhóm yêu cầu refresh cũng là JWT, bảng 7 vẫn dùng được làm
allowlist bằng hash, nhưng phải xác minh đúng loại/chữ ký/issuer/audience và
đối chiếu account/family/cv với dòng lưu; access JWT không được dùng thay
refresh. Cần chốt biến thể đó trước khi implement, không tự coi đã được duyệt.

Refresh ngẫu nhiên do CSPRNG sinh 32 byte, không lấy UUID/mật khẩu/mã căn làm
bí mật. SHA-256 phù hợp đối chiếu bí mật entropy cao này; mật khẩu người dùng
vẫn dùng PasswordEncoder phù hợp, không đổi sang SHA-256 như refresh token.
Không log token thô, cookie, Authorization hoặc token_hash; không nhận hash
do client gửi thay token. DB bị đọc lộ hash không được biến hash đó thành
credential có thể dùng trực tiếp ở refresh endpoint.

### 13.2. Claims access JWT đề xuất

| Claim/header | Ý nghĩa cho BlueMoon |
|---|---|
| sub | account_id dạng chuỗi; backend đọc account rồi lấy PERSON đã liên kết từ DB |
| iss, aud | Bên cấp và API nhận; lấy từ cấu hình, validator kiểm tra đúng giá trị |
| iat, exp | NumericDate theo giây UTC; thời điểm cấp và hết hạn |
| cv | Snapshot account.credentials_version |
| fid | Private claim chứa family_id, dùng xác định nhóm đã bị thu hồi hay chưa |
| jti | ID token riêng để truy vết nếu cần, không thay bí mật hoặc bắt buộc lưu từng access JWT |
| alg, typ | Thuật toán do server cho phép và loại access token; không để token tự chọn thuật toán xác minh |

Không nhúng mật khẩu/hash, CCCD, hồ sơ nhân khẩu hoặc hóa đơn vào JWT. Chữ ký
không làm payload bí mật. Không tin role từ client; trong phương án gọn này
backend lấy quyền hiện hành từ DB. sub/claims chuẩn theo
[RFC 7519](https://www.rfc-editor.org/rfc/rfc7519.html#section-4.1); cv/fid là
quy ước riêng của ứng dụng, không phải claims chuẩn bắt buộc của JWT.

Dùng thư viện/Spring Security hỗ trợ JWT, không tự viết crypto/parser. Key
không commit vào Git; chốt thuật toán và cấp/đổi key ở bước triển khai.
Validator phải kiểm tra chữ ký, thuật toán cho phép, iss/aud, exp và các mốc
thời gian liên quan, không chỉ decode. Loại token phải được phân biệt để
không dùng nhầm access với refresh. Xem
[RFC 8725](https://www.rfc-editor.org/rfc/rfc8725.html#section-3).

### 13.3. Access JWT vẫn đọc DB để thu hồi ngay

Sau khi xác minh JWT, backend đọc account theo sub, đối chiếu cv và kiểm tra
trạng thái phù hợp endpoint. Đồng thời phải tồn tại dòng refresh_token cùng
account/fid/cv còn mở và now < expires_at. Đọc role hiện hành và kiểm tra quyền
bản ghi trước khi thao tác nghiệp vụ. Không lấy person_id trong body làm
căn cứ quyền. Pending chỉ dùng được các thao tác tài khoản/xác minh đã cho phép.

Như vậy logout một family làm access JWT của family đó bị từ chối ở request
tiếp theo, dù exp chưa tới. Đổi mật khẩu/quyền hoặc vô hiệu hóa account làm
tăng cv và thu hồi các family; token cũ không được tiếp tục refresh. Đề xuất
đặt access exp = min(now + access TTL, expires_at của family) để không phát
hành vé vượt hạn đăng nhập tuyệt đối. Không dùng cache trễ cho các kiểm tra
này trong phiên bản môn học. Không thể thu hồi ngược tác động của request đã
đang thực thi chỉ bằng thay cv.

Đây là JWT có kiểm tra trạng thái server, không phải tuyên bố hoàn toàn
stateless hoặc không chạm DB. Không có session_id làm bearer credential;
family vẫn là nhóm đăng nhập phục vụ rotation/thu hồi. Vấn đề invalidation
được giải thích ở [OWASP JWT](https://cheatsheetseries.owasp.org/cheatsheets/JSON_Web_Token_Cheat_Sheet.html).

### 13.4. Lưu token phía web

Đề xuất triển khai cùng origin: access JWT ở bộ nhớ frontend, gửi bằng
`Authorization: Bearer <access-token>`. Refresh token trong cookie HttpOnly,
Secure, SameSite=Lax, Path=/, không có Domain; có thể dùng tên
`refresh_token` (hoặc `__Host-refresh_token`). Đây là cấu hình HTTPS đề xuất, không tự đổi cờ
Secure trong production để chiều môi trường HTTP local. Cookie không phải
session_id và API nghiệp vụ không được nhận refresh cookie thay Bearer JWT.

Khi reload trang, frontend gọi refresh để lấy access mới. Không đặt access
hoặc refresh vào URL/log/localStorage dài hạn. Cookie HttpOnly không làm
XSS vô hại: mã độc vẫn có thể điều khiển thao tác trong trình duyệt.
Các thuộc tính cookie được tham khảo từ
[OWASP Session Management](https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html).

Vì refresh cookie được trình duyệt tự gửi, các thao tác login/refresh/logout
vẫn cần bảo vệ CSRF phù hợp: kiểm tra Origin và dùng cơ chế CSRF token được
kiểm chứng khi áp dụng cookie. Không chỉ dựa vào CORS/SameSite; không tắt
CSRF toàn bộ chỉ vì có JWT. Nếu web/API khác origin, phải rà soát lại cookie,
CORS allowlist và CSRF thay vì giữ nguyên cấu hình trên. Theo
[OWASP CSRF Prevention](https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html).

## 14. Các luồng xác thực

Các bước dưới đây là thiết kế đề xuất để lập trình, không phải endpoint/code
đã chạy. Transaction phải dùng cùng thứ tự khóa account trước token; lookup
hash ban đầu chỉ để tìm account, sau khi khóa phải đọc/kiểm tra lại token.

### 14.1. Đăng ký, xác minh và bootstrap

Giữ luồng ở mục 9: đăng ký PENDING_VERIFICATION, gửi đơn, ADMIN đối chiếu PERSON
và duyệt/từ chối. Đơn nằm trong DB, ADMIN offline không mất. Khi duyệt cấp USER
và đổi trạng thái, tăng cv/thu hồi token pending trong transaction để đăng nhập
lại lấy ngữ cảnh đã xác minh. Không public signup ADMIN hoặc nhân viên.

MANAGER nhập PERSON tối thiểu; chưa cần căn/ownership/household để xác thực
account. Tên/mã căn tự khai không phải bằng chứng tự động. Bốn role là danh
mục đã chốt, nhưng SQL review không INSERT role/account. Bootstrap ADMIN và
nhân viên cần bước được kiểm soát, password hash từ backend và dữ liệu do nhóm
cung cấp; không hardcode tài khoản/mật khẩu hoặc PERSON thật giả định.

### 14.2. Đăng nhập

1. Kiểm tra username/password bằng encoder; áp dụng trạng thái và khóa tạm
   theo chính sách được duyệt. Trả lỗi không tiết lộ username có tồn tại.
2. Trong transaction, khóa account, kiểm tra lại trạng thái và credentials
   version; reset bộ đếm sai theo chính sách. Sinh family UUID mới và bí mật
   refresh mới; đặt hạn tuyệt đối family, không lấy từ input client.
3. INSERT refresh_token có hash, cv hiện tại, created_at và expires_at; các
   trường used/revoked/reason NULL. Ký access JWT có cùng account/fid/cv.
4. Commit trước khi gửi access/cookie thành công ra client. Nếu lỗi cấp/ký
   token trước commit thì rollback, không báo login thành công.

Không cho token mới vượt quyền account pending. Không tự chốt chỉ cho một
thiết bị đăng nhập; giới hạn số family/thiết bị và lockout threshold còn mở.

### 14.3. Refresh thành công và rotation

Giả sử family F có token R1 chưa dùng. Client gửi R1, không gửi account_id hay
family_id tùy chọn để backend phát token cho người khác.

1. Đọc bí mật từ cookie theo quy ước; kiểm tra định dạng/kích thước, tính hash
   phía server. Hash không tồn tại thì từ chối; không tự tạo family từ input.
2. Khóa account rồi khóa/đọc lại dòng token. Kiểm tra trạng thái, cv, now <
   expires_at, chưa thu hồi và chưa dùng. Tất cả quyết định dựa dữ liệu sau khóa.
3. Ghi used_at cho R1 trước. Khi đó open_family_id của R1 thành NULL, giải
   phóng UNIQUE. Sinh R2 mới, INSERT cùng account/F/cv/expires_at, created_at
   mới, used/revoked NULL. Không UPDATE hash của R1 để tái sử dụng dòng cũ.
4. Ký access JWT mới và ghi audit an toàn theo nhu cầu. Commit tất cả rồi mới
   gửi access JWT + cookie R2. Bất kỳ lỗi trước commit phải trả R1 về trạng
   thái cũ bằng rollback, không để client mất token chỉ vì INSERT/sign lỗi.

Sau rotation chỉ R2 dùng refresh tiếp được. Access JWT cũ chưa hết hạn vẫn có
thể dùng vì cùng family/cv còn hợp lệ; refresh không phải tự động logout mọi
access JWT trong nhóm. Không tăng cv ở mỗi lần refresh.

### 14.4. Dùng lại token cũ hoặc gửi đồng thời

Nếu R1 đã used mà lại xuất hiện khi family chưa hết hạn, đề xuất coi là reuse:
thu hồi toàn bộ family F, lưu lý do REUSE_DETECTED và audit, rồi trả 401.
Access JWT của F cũng bị bác bởi kiểm tra family, không khóa account hoặc tự
thu hồi family khác từ sự kiện này. Token lạ không khớp DB không được dùng
để thu hồi family tùy ý.

**Phải commit việc thu hồi rồi trả lỗi.** Không throw lỗi trong transaction
khiến rollback mất revoked_at/audit rồi vẫn tưởng đã chặn kẻ giữ token cũ.
Rotation/reuse là cách tham khảo từ
[RFC 9700, mục 4.14](https://www.rfc-editor.org/rfc/rfc9700.html#section-4.14).
BlueMoon không vì vậy tự trở thành OAuth/OIDC server hay triển khai thêm SSO.

Hai request cùng R1 được tuần tự hóa: một request có thể rotation, request sau
thấy used và theo chính sách nghiêm ngặt ở trên sẽ thu hồi F. Đây là trade-off
cần duyệt, không phải tuyên bố cả hai request đều thành công. Frontend phải
gộp refresh đang chạy và phối hợp giữa các tab, không refresh song song tùy ý.
Nếu response R2 bị mất sau commit, retry R1 có thể buộc đăng nhập lại. Chưa
thiết kế grace window, replay cache hoặc idempotent refresh để giữ project gọn.

### 14.5. Logout và thay đổi bảo mật

| Hành động đề xuất | Thay đổi trong DB | Tác động |
|---|---|---|
| Logout đăng nhập hiện tại | Khóa account, thu hồi mọi dòng trong family được xác thực, ghi audit; không tăng cv | Family hiện tại mất refresh và access ở request sau; family khác không bị ảnh hưởng |
| Logout tất cả | Khóa account, tăng cv, thu hồi mọi family, ghi audit trong một transaction | Mọi token của account phải đăng nhập lại |
| Đổi mật khẩu | Lưu password hash mới, tăng cv, thu hồi mọi family và audit cùng transaction | Token giữ cv cũ không refresh/truy cập tiếp; không chỉ đổi password_hash |
| ADMIN đổi role hoặc mở lại staff theo giới hạn cũ | Gán/thu hồi role, tăng cv, thu hồi token và audit cùng transaction | Buộc đăng nhập lại; không tự sửa mình hoặc tài khoản ADMIN qua luồng này |
| Vô hiệu hóa account | Đổi DISABLED, tăng cv và thu hồi token trong transaction | Không thể dùng token cũ hoặc refresh; không xóa PERSON/dữ liệu nghiệp vụ |

Scope logout là đề xuất cần duyệt trước implement; không suy từ JWT rằng
logout mặc định là toàn bộ thiết bị. Backend lấy family từ JWT đã xác minh
hoặc refresh token thật, không tin fid/account_id tự khai. Xóa cookie với đúng
Path/Domain đã đặt và xóa access trong bộ nhớ; chỉ xóa cookie là chưa thu hồi
bản sao token bị lộ. Logout hiện tại nên idempotent với token đã thu hồi.
Account hết hạn access có thể logout bằng refresh cookie được kiểm tra phù
hợp thay vì buộc refresh thành công trước mới cho xóa đăng nhập.

locked_until là khóa đăng nhập tạm, khác DISABLED. Ngưỡng/số phút khóa và việc
khóa tạm có ảnh hưởng access đang có hay không cần chốt riêng; không mặc nhiên
áp dụng mọi hành vi DISABLED cho trường này chỉ vì tên đều là khóa.

### 14.6. Giữ lịch sử và giới hạn hiện tại

Không xóa R1 ngay khi rotation vì mất khả năng phát hiện dùng lại. Giữ token
history ít nhất hết family expiry; đề xuất access cũng không vượt hạn đó.
Job/retention thêm bao lâu là OPEN, chưa có SQL dọn dữ liệu hay tự DELETE.
Không lưu IP/user-agent/device fingerprint hoặc thêm màn hình thiết bị lúc này.

Bảng đơn lẻ không thay backend transaction, không tự kiểm tra quyền reviewer,
không tự hash hay xác minh JWT và không bảo vệ khỏi XSS/CSRF. Các bài test
engine/HTTP ở Sprint 1 mới xác nhận được cơ chế thực tế, không phải sơ đồ này.

## 15. Phạm vi và nghiệm thu Sprint 1

### Chức năng đưa vào backlog

- Đăng nhập, đăng xuất, đổi mật khẩu, xem tài khoản hiện tại và tự refresh.
- Đăng ký/gửi đơn; ADMIN xem hàng đợi, duyệt hoặc từ chối; MANAGER có cách nhập
  PERSON tối thiểu được phân quyền. Không tự mở quyền quản lý tài sản/tài chính.
- Quản trị account/role trong các giới hạn đã chốt, hoặc tách story nhỏ theo
  sức nhóm; mọi thay đổi quyền đã triển khai phải có thu hồi token tương ứng.
- UI gọi API thật, cookie/CSRF hợp lệ; access hết hạn chỉ thử refresh có kiểm
  soát rồi retry request phù hợp tối đa một lần khi 401 được trả trước xử lý
  nghiệp vụ. Không tự retry write khi mất response/không rõ đã commit; 403
  không tự thành vòng refresh.
- OpenAPI, migration/JPA và kiểm thử khi bắt đầu implement. Các đường dẫn API
  và wire contract Sprint 1 chưa được xác nhận chỉ bởi tài liệu database này.

Không làm Property/Ownership/Residency/Billing, Android, OTP/email verification,
quên mật khẩu tự phục vụ, social login, OAuth provider hoặc màn hình quản lý
thiết bị trong đợt thiết kế này. Không suy việc chưa có hóa đơn là được public
admin CRUD hoặc bỏ phân quyền.

### Checklist nghiệm thu đề xuất, chưa phải test đã chạy

- [ ] SQL mới tạo được trong DB test trống; Hibernate validate khớp 7 bảng.
- [ ] Tất cả FK Identity nội bộ; nhiều pending account/PERSON thiếu giấy tờ vẫn
  được NULL; một PERSON không có hai account, một account không có hai đơn pending.
- [ ] Token lỗi chữ ký, alg, iss/aud, exp hoặc sai loại đều bị từ chối.
- [ ] Pending không gọi API nghiệp vụ; không tự gán role hoặc tự link PERSON.
- [ ] DB chỉ lưu hash refresh, không trả/log hash hoặc token thô ngoài kênh cấp.
- [ ] R1 thành công tạo R2, cùng family/cv/hạn tuyệt đối, khác bí mật/hash.
- [ ] Rollback giữa dùng R1 và INSERT R2 không làm mất R1 hoặc lộ token chưa commit.
- [ ] DB chặn hai dòng open cùng family; hai family khác vẫn được mở đồng thời.
- [ ] Reuse R1 thu hồi F và commit audit trước 401; access của F không còn dùng.
- [ ] Hai refresh cùng token, retry sau response bị mất và nhiều tab có kết quả
  đúng chính sách đã duyệt; không tuyên bố xử lý retry trong suốt khi chưa có.
- [ ] Logout hiện tại không thu hồi family khác; logout-all/đổi mật khẩu/đổi
  quyền/khóa account vô hiệu hóa token theo phạm vi đã duyệt.
- [ ] Hạn refresh không trượt sau rotation; access mới không vượt family expiry.
- [ ] Cookie có đúng flags, CSRF được kiểm tra; không tắt CSRF toàn hệ thống.
- [ ] Test JUnit và MySQL/Testcontainers thực sự chạy; kiểm thử HTTP/frontend
  chứng minh đăng nhập, refresh và quyền. Không dùng static lint làm bằng chứng.

Nhóm duyệt các đề xuất trong mục 13.1 trước khi code: đặc biệt định dạng refresh,
TTL, cookie/deploy origin và logout/reuse nghiêm ngặt. Sau đó triển khai từng
story nhỏ, không coi việc đã có 7 bảng là Sprint 1 hoàn thành.
