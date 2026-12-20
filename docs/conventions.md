# Quy ước chung của nhóm BlueMoon

Nguồn: thống nhất ngày 09/11/2026; mục 2, 5, 7, 8 bổ sung và mục 9–11 thêm ngày 14/11/2026. Sửa file này khi nhóm đổi quy ước.

Ranh giới module (tầng, package `api`, `shared`) ở [architecture.md mục 3.1](architecture.md#31-ranh-giới-module-tầng-package-api-và-shared). File này nói về cách làm việc hằng ngày.

## 1. Test: MySQL local, đầy đủ trước khi tạo PR

- Mỗi người tạo một database **riêng cho test** trên MySQL local, ví dụ `bluemoon_test`, tách khỏi DB dùng để chạy app.
- `src/test/resources/application.yaml` trỏ tới DB này. URL, user, password đọc từ biến môi trường (ví dụ `TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD`). **Không commit mật khẩu.**
- Bật Flyway và `ddl-auto: validate` giống khi chạy app. Bỏ H2 và `create-drop` (bỏ dependency `h2`). Test thuần Mockito không cần DB.
- Khi pull về migration mới mà Flyway báo lỗi thứ tự thì xóa và tạo lại `bluemoon_test`. Không chạy `flyway clean` trên DB nào khác ngoài DB test.
- Docker/Testcontainers và CI: làm sau, không bắt buộc lúc này.

**Trước khi tạo PR phải có test đầy đủ cho chức năng.** Được dùng AI để viết test, nhưng người làm phải tự chạy, đọc kết quả và hiểu từng test.

"Đầy đủ" nghĩa là mỗi chức năng có test cho:
- trường hợp thành công;
- dữ liệu sai → 400;
- chưa đăng nhập → 401, sai quyền hoặc account chưa ACTIVE → 403;
- xung đột hoặc vi phạm luật → 409 (ví dụ trùng mã, sai trạng thái);
- trường hợp biên của luật (ngày biên, chồng lấn khoảng thời gian…);
- nếu có migration: chạy được từ DB trống và `validate` qua.

Trong PR ghi lệnh đã chạy và kết quả thật (số test, pass/fail). Không tắt hay xóa test để làm xanh. AI không được tự ghi là đã test thành công.

## 2. Lỗi và phân trang của API

- Lỗi trả về dạng `ProblemDetail`, mã lỗi đặt trong khóa **`code`**, thông báo bằng **tiếng Anh**. Frontend hiển thị tiếng Việt dựa trên `code`.
- Các module ném exception dùng chung trong `shared/exception` (`BusinessException`, `ConflictException`, `ResourceNotFoundException`), không viết `@RestControllerAdvice` riêng.
- Chọn exception theo loại lỗi, khớp với mục 1:

  | Loại lỗi | Exception | Status |
  |---|---|---|
  | Dữ liệu sai mà DTO không bắt được (ngày ở tương lai, `validTo <= validFrom`, page sai) | `BusinessException` | 422 |
  | Vi phạm luật hoặc sai trạng thái (trùng mã, đã đóng, chồng lấn) | `ConflictException` | 409 |
  | Không tìm thấy | `ResourceNotFoundException` | 404 |

  Body JSON hỏng, tham số sai kiểu và lỗi UNIQUE/FK của DB do `GlobalExceptionHandler` xử lý chung; module không tự bắt chỉ để đổi status. Module chỉ bắt lỗi DB khi cần trả mã lỗi riêng (ví dụ `UNIT_CODE_ALREADY_EXISTS`).

  **Cập nhật theo [ADR-001](decisions/ADR-001-full-audit-and-refactor.md) (`2026-12-20`):** nhóm chốt giữ **`422 Unprocessable Entity`** cho `BusinessException` (khớp code, toàn bộ `docs/api/*.md`, Frontend và bộ test). Trong thời gian chuyển đổi, `GlobalExceptionHandler` vẫn trả cả `code` và `errorCode` để tương thích test cũ; khi mọi test đã chuyển sang `$.code` mới bỏ `errorCode`. Các lỗi JSON hỏng, tham số sai kiểu, `ConstraintViolationException` và `HandlerMethodValidationException` đều trả `400`.
- Mã lỗi riêng của module khai báo trong module (ví dụ một lớp hằng `ResidencyErrors`) và liệt kê trong `docs/api/<module>.md`. Không gom mã của mọi module vào một file chung.
- Danh sách có phân trang trả về **`PageResponse` dùng chung** tại `shared/api/PageResponse`, không trả `Page` của Spring trực tiếp, không tạo record phân trang riêng.

## 3. Ai quyết các điểm mở trong module

- Người làm module tự quyết các điểm mở của module mình: thời hạn token, phạm vi logout, quy tắc ngày hiệu lực, loại biến động…
- Quyết định phải được **ghi vào `docs/domain.md`** (mục 6, điểm O-x tương ứng) **trong cùng PR với code**. Như vậy người khác đọc tài liệu là biết, không phải đọc code.
- Quyết định ảnh hưởng module khác (ví dụ tên hàm dùng chung) thì báo cho người liên quan trước khi đổi.

## 4. Nhân khẩu (Person)

- Person giữ ở module **identity**, do Phuc làm. Household chỉ lưu `person_id` và gọi hàm kiểm tra Person của identity; không tạo bảng hay entity Person riêng.
- Thêm nhân khẩu vào hộ làm theo **2 bước API**:
  1. tìm người qua `GET /api/v1/persons`; chưa có thì tạo qua `POST /api/v1/persons`;
  2. thêm vào hộ bằng `personId`.

  Nếu dừng ở bước 1, Person đã tồn tại nhưng chưa thuộc hộ nào; điều này hợp lệ.
- **Thêm các trường nhân khẩu.** Gợi ý dưới đây; người làm Household chốt danh sách cuối cùng và gửi cho người làm Identity:

| Trường gợi ý | Đặt ở đâu | Lý do |
|---|---|---|
| Bí danh, nơi sinh, nguyên quán, dân tộc, nghề nghiệp, nơi làm việc, ngày cấp CCCD, nơi cấp CCCD | Bảng `person` (identity) | Là thông tin của bản thân người đó, không đổi khi chuyển hộ |
| Ngày đăng ký thường trú (ngày vào hộ), địa chỉ thường trú trước khi chuyển đến | Module household (membership hoặc biến động "chuyển đến") | Gắn với việc cư trú, mỗi lần chuyển một khác |

- Các cột mới đều **cho phép NULL**, vì bảng đã có dữ liệu (AGENTS mục 4). Không trả các trường này trong response đăng nhập.

## 5. Migration: số, tên và ghi chú

- Số version chọn **lúc merge**: bằng số lớn nhất trên `main` cộng 1. Trong giai đoạn tích hợp (mục 10), số lấy theo nhánh `residency`: hiện có V1, V3 (identity), V4 (BM-006), V5 (BM-007), V6–V7 (residency); migration mới bắt đầu từ V8, lấy theo mục 9.
- Đổi số thì đổi cả tên file lẫn dòng comment đầu file, rồi chạy lại từ DB trống. Không sửa migration đã merge.
- Để người khác đọc là biết migration làm gì:
  1. **Tên file** mô tả nội dung: `V5__create_household_membership.sql`.
  2. **Comment đầu file** theo mẫu:
     ```sql
     -- Migration: V5__create_household_membership.sql
     -- Module: residency (BM-008)
     -- Nội dung: tạo bảng household, household_membership
     -- Phụ thuộc: V1 (person, user_account)
     ```
  3. **Commit message** nêu version, ví dụ `feat(residency): add household tables (V5)`.
  4. **Mô tả PR** có dòng: "Migration V5: tạo bảng … cho chức năng …".
- Mỗi migration chỉ chứa thay đổi của một chức năng.

## 6. Ngày và thời gian (dùng chung mọi module)

- Theo L-14: thời điểm thao tác lưu UTC (`Instant`); ngày hiệu lực dùng `LocalDate`; "hôm nay" tính theo múi giờ `Asia/Ho_Chi_Minh`. Lấy thời gian qua bean `Clock` dùng chung (`shared/time`), không gọi `Instant.now()` trực tiếp.
- Khoảng hiệu lực viết dạng **`[validFrom, validTo)`**: có hiệu lực từ `validFrom` tới hết ngày trước `validTo`; `validTo = null` là còn hiệu lực. BM-008 đã dùng quy ước này; Property và các module sau dùng giống vậy.

## 7. Quyền tạm thời theo role (gợi ý, người làm module có thể chỉnh và ghi vào O-01)

| Chức năng | ADMIN | MANAGER | ACCOUNTANT | USER |
|---|---|---|---|---|
| Account, role, duyệt đơn xác minh, đặt lại mật khẩu | ✓ | | | |
| Tạo/sửa/tìm Person (nhân khẩu) | ✓ (giữ như hiện tại, để đối chiếu khi duyệt) | ✓ | | |
| Căn: tạo, sửa, kích hoạt, xóa nháp | | ✓ | | |
| Căn: xem, tìm | | ✓ | ✓ | |
| Sở hữu, người chịu phí: ghi | | ✓ | | |
| Sở hữu, người chịu phí: xem | | ✓ | ✓ | |
| Hộ, thành viên, biến động: ghi | | ✓ | | |
| Hộ, thành viên, biến động: xem | | ✓ | ✓ | |
| Xem/sửa liên hệ của mình, đổi mật khẩu | ✓ | ✓ | ✓ | ✓ |

Mọi API nghiệp vụ đều yêu cầu account **ACTIVE** (kiểm tra qua hàm dùng chung trong `security/`). Chỉ dùng `.authenticated()` là không đủ, vì account chưa xác minh cũng có JWT.

- Hàm dùng chung là bean `security/CurrentAccount`, gọi trong service, ví dụ `currentAccount.requireActive(RoleCode.MANAGER)` trả account id của người thao tác. Phuc tạo bean này; khi chưa có, module dùng tạm bản đang có và không viết thêm bản mới.
- Quyền theo role của module kiểm tra trong service, **không** thêm `requestMatchers` vào `SecurityConfig`. `SecurityConfig` chỉ giữ endpoint public và `/api/v1/** authenticated`, nên module mới không phải sửa file này.

## 8. Ai được sửa file nào

| Khu vực | Người sửa | Người khác cần thay đổi thì |
|---|---|---|
| `security/`, `shared/` (gồm `exception/`, `api/`, `time/`), `identity/` (gồm Person), `config/`, `src/test/resources/application.yaml`, `src/test/java/.../shared/`, `docs/api/identity.md` | Phuc | Nhắn Phuc |
| `property/`, `docs/api/property.md`, `src/test/resources/property/` | thanhnguyen4079 | Nhắn người làm |
| `residency/`, `docs/api/residency.md`, `src/test/resources/residency/` | hunganh | Nhắn người làm |
| Module mới (`billing/`, `collection/`…) | Người nhận item trong backlog | Nhắn người làm |
| `frontend/` | NhatMinh0311 | Nhắn người làm |
| `pom.xml`, `src/main/resources/application.yaml` | Ai cần thì sửa, nhưng phải ghi lý do trong PR | — |
| `src/main/resources/db/migration/` | Mỗi người chỉ thêm file mới của module mình; không sửa file của người khác (mục 5, 9) | — |
| `docs/backlog.md` | Mỗi người chỉ sửa dòng item của mình | — |
| `docs/domain.md` | Mỗi người sửa điểm O-x của module mình | — |
| `AGENTS.md`, `CLAUDE.md`, `GEMINI.md`, `.github/copilot-instructions.md`, `docs/architecture.md`, file này | Cả nhóm; sửa phải được nhóm đồng ý | Nêu trong nhóm trước |

## 9. File dùng chung: ai cũng cần nhưng không ai sửa "cho tiện"

Đây là những file hay gây conflict nhất. Luật chung: **module không sửa file dùng chung chỉ để thêm phần của module mình.**

| File | Luật |
|---|---|
| `SecurityConfig` | Không thêm quyền của module (mục 7). |
| `GlobalExceptionHandler` | Không thêm handler cho module (mục 2). Thiếu loại lỗi chung thì nhắn Phuc. |
| `shared/`, `security/` | Chỉ thêm, không đổi chữ ký đang dùng; mỗi thay đổi một commit riêng (architecture.md mục 3.1). |
| `src/main/resources/application.yaml` | Cấu hình riêng của module đặt dưới `bluemoon.<module>.*`, đọc bằng `@ConfigurationProperties` trong module. Không có giá trị mặc định cho secret. Một commit riêng, có ghi lý do. |
| `pom.xml` | Thêm hoặc đổi dependency phải hỏi nhóm trước (AGENTS.md mục 1); một commit riêng. |
| Migration | Trước khi tạo file: pull nhánh đang làm, lấy số lớn nhất hiện có cộng 1, commit và push file migration **sớm** để giữ số; kiểm tra lại số lúc merge (mục 5). Mỗi file chỉ thuộc một module; comment đầu file theo mẫu ở mục 5. Sửa nội dung một migration chưa merge (V3–V7 hiện nay) làm đổi checksum: báo nhóm để mọi người xóa và tạo lại `bluemoon_test`. |
| `docs/domain.md`, `docs/backlog.md` | Chỉ sửa mục O-x hoặc dòng BM của mình; không sửa định dạng, bảng hoặc thứ tự của cả file. |
| Test fixture | Đặt ở `src/test/resources/<module>/`. Khi Phuc đã chuyển `src/test/resources/application.yaml` sang MySQL và có base test chung, không chép khối cấu hình `spring.datasource...` vào từng lớp test nữa (hiện 5 lớp đang chép: 3 lớp property, 2 lớp residency). |

## 10. Giai đoạn tích hợp trên nhánh `residency`

Nhánh `residency` hiện chứa đủ code của `identity`, BM-006 và BM-007. Nhóm sửa lỗi review trên nhánh này rồi merge một lần vào `main`. Cho tới khi merge xong:

- **Không commit** lên `identity`, `feat/BM-006-property-units`, `feat/BM-007-ownership-billing-responsibility` nữa. Sau khi `residency` vào `main` thì xóa các nhánh đó.
- Không push thẳng vào `residency`. Mỗi việc tạo nhánh ngắn từ `origin/residency`, tên `fix/<module>-<mô-tả>` (ví dụ `fix/identity-lockout`, `fix/shared-error-format`), mở PR vào `residency`, ít nhất một người khác review.
- Thứ tự: thay đổi `shared`/`security`/test config merge trước; sau đó các module sửa song song.
- **Một commit chỉ đụng một module**, message `<type>(<module>): ...`. Thay đổi `shared` tách commit riêng.
- Trước khi push: `git pull --rebase origin residency`. Không force-push lên `residency`.
- Không reformat, đổi khoảng trắng hoặc sắp lại import ở file không thuộc việc đang làm. Tắt "optimize imports / reformat on save" của IDE với file của người khác.
- Merge `residency` vào `main` bằng merge commit (không squash) để giữ tác giả từng commit. PR ghi đủ BM-001..BM-009 và các migration. Sau đó quay về quy trình trong `CONTRIBUTING.md`.

## 11. Dùng AI (Claude, Codex, Copilot, Gemini, Cursor…)

- Luật cho AI nằm ở `AGENTS.md`. Các file `CLAUDE.md`, `GEMINI.md`, `.github/copilot-instructions.md` chỉ trỏ về `AGENTS.md`, không chép luật sang. Đổi luật thì sửa `AGENTS.md` hoặc file này, không sửa file trỏ.
- Mở phiên AI thì nói rõ **mình là ai và phụ trách module nào**, ví dụ: "Tôi là hunganh, phụ trách residency". AI chỉ sửa file thuộc phần đó (mục 8).
- AI đề xuất sửa file của người khác thì không chấp nhận ngay: gửi đề xuất cho người sở hữu trước.
- Người làm vẫn chịu trách nhiệm cho code AI viết: tự đọc diff, tự chạy test (mục 1).

