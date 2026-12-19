# Sprint 2 - Tài sản, Cư trú và Chuẩn hóa Kiến trúc Liên Module

## 1. Thông tin

- **Trạng thái kế hoạch:** Closed
- **Ngày bắt đầu / kết thúc và cadence:** `2026-11-07` – `2026-11-25` (2 tuần triển khai chính + 4 ngày ổn định & review hợp nhất PR #7)
- **Product Owner / Scrum Master:** Hồ Sỹ Toàn (`allking1`)
- **Developers tham gia:** `thanhnguyen4079` (`property`), `hunganh` (`residency`), `Le Quang Phuc` (`shared`, `security`, `identity`)
- **Capacity, ngày vắng và phụ thuộc môi trường:** Môi trường test chuyển hoàn toàn sang MySQL 8 (`bluemoon_test`) + Flyway + `ddl-auto: validate` (gỡ H2). Phụ thuộc kết quả Sprint 1 (`BM-001..BM-005`).
- **Nguồn trạng thái item:** [backlog.md](../backlog.md)

## 2. Sprint Goal

Ban quản lý có thể quản lý trọn vẹn căn hộ (`Unit`), quan hệ sở hữu/chuyển nhượng/người chịu phí, hộ khẩu và lịch sử cư trú tách bạch trên MySQL thật; toàn bộ 3 module nền (`identity`, `property`, `residency`) giao tiếp qua contract `<module>.api` và bộ dùng chung `shared`/`security` trước khi hợp nhất lên `main`.

## 3. Phạm vi được chọn trong Planning

| Backlog ID | Hành vi/kết quả | Acceptance / phụ thuộc | Ước lượng nhóm | Owner |
|---|---|---|---|---|
| BM-006 | Tạo `DRAFT`, sửa (optimistic lock `version`), lọc phân trang, xóa cứng `DRAFT`, kích hoạt `ACTIVE` và khóa bất biến `unitType`/`billableAreaM2` cho `Unit` (`V4`) | O-05, L-01, L-04; [property.md](../api/property.md) | Chưa dùng story point | `thanhnguyen4079` |
| BM-007 (`007a..007d`) | Sở hữu đồng chủ (`sharePercentage <= 100%`), đại diện chịu phí / `BUILDING_TENANT`, chuyển nhượng theo `[validFrom, validTo)`, đóng kỳ có audit và snapshot ngày 01 (`V5`, `V8`) | O-06, L-02, L-03, L-04; [property.md](../api/property.md) | Chưa dùng story point | `thanhnguyen4079` |
| BM-008 | Tạo/xem/lọc hộ, thêm/rời `MEMBER`, đổi `HEAD`, đóng hộ và hủy lịch thay đổi tương lai (`V6`) | O-07, L-05; phụ thuộc `PersonDirectory`; [residency.md](../api/residency.md) | Chưa dùng story point | `hunganh` |
| BM-009 (`009a..009d`) | Nhận/chuyển/rời căn ở chính cho hộ (`APARTMENT`/`PENTHOUSE` `ACTIVE`), hủy lịch tương lai, tra cứu lịch sử và khóa concurrency (`V7`, `V9`) | O-07, L-05; phụ thuộc `UnitLookup`; [residency.md](../api/residency.md) | Chưa dùng story point | `hunganh` |
| Enabler (Kiến trúc dùng chung) | Gỡ H2 chuyển MySQL test, bổ sung `shared/api/PageResponse`, `shared/time/TimeConstants`, `security/CurrentAccount`, `identity.api.PersonDirectory`, `property.api.UnitLookup`, Swagger & bộ quy ước nhóm | [conventions.md](../conventions.md), [architecture.md](../architecture.md#31-ranh-giới-module-tầng-package-api-và-shared) | Chưa dùng story point | `Le Quang Phuc`, `allking1`, `thanhnguyen4079`, `hunganh` |

- **Ngoài phạm vi Sprint 2:** Billing (`BM-010..012`), Collection (`BM-013..014`), Contribution (`BM-015..016`), Frontend Web (`BM-021`), Notification (`BM-022`), Chatbot (`BM-023`).

## 4. Kế hoạch thực hiện

Triển khai theo **3 Track song song** và hội tụ trên nhánh tích hợp `residency` → `fix/residency-review-fixes`:

1. **Track A — Property (`thanhnguyen4079`, `11/11`–`21/11`):**
   - Hoàn thiện `BM-006` (`V4`, `5372139`, `ef75635`) và hardening `version`/FK guard (`67d94b3`, `f592b13`).
   - Hoàn thiện `BM-007a..007d` (`V5` `8690715`, `V8` `d9c0353`, `581b6e0`, `6531a1d`).
   - Cung cấp interface công khai `property.api.UnitLookup` (`af8f170`, `105c0e9`, `0f9f7be`) và chuyển sang dùng `shared`/`CurrentAccount` (`abe7873`).
2. **Track B — Residency (`hunganh`, `11/11`–`22/11`):**
   - Hoàn thiện `BM-008` (`V6`, `aacb397`, `396d09b`, `ad9e894`, `7fd462a`) và `BM-009a..009d` (`V7`, `4226f9e`, `ec11163`, `dba5bc5`).
   - Chuyển sang gọi `property.api.UnitLookup` (`8b73ddd`) và `identity.api.PersonDirectory` + `CurrentAccount` (`1a6a7bb`).
   - Gia cố concurrency ghi đa luồng bằng bảng khóa `residency_lock` (`V9`) và retry deadlock (`a01e08d`).
3. **Track C — Shared, Security, Identity & Quy ước nhóm (`Le Quang Phuc` + `allking1`, `14/11`–`21/11`):**
   - Chốt luật phân tầng, ranh giới module và quy trình nhánh tích hợp (`17bfb74`, `1346046`, `14dce6c`).
   - Gỡ H2, chuyển sang MySQL test (`2fac8ff`, `5e8eaf7`); cung cấp `PersonDirectory`, `CurrentAccount`, `PageResponse`, `TimeConstants`, Swagger và test (`05a2cf3`..`a8e5c59`, `2650743`, `101e185`, `fcc1224`).

## 5. Acceptance và demo

- **Dữ liệu giả / chuẩn bị:** Chạy Flyway từ DB MySQL trống `bluemoon_test` (`V1`, `V3`–`V9`), seed tài khoản test `ADMIN`/`MANAGER`/`ACCOUNTANT`/`USER`.
- **Kịch bản demo xuyên API:**
  1. `MANAGER` tạo căn `DRAFT`, sửa thông tin, kích hoạt `ACTIVE`; thử sửa `billableAreaM2` hoặc xóa căn `ACTIVE` bị chặn `409`.
  2. Ghi nhận đồng sở hữu (`<= 100%`), gán đại diện chịu phí `OWNER`, thử gán `BUILDING_TENANT` chồng lấn bị chặn `409`; chuyển nhượng tại `transferDate` đóng kỳ cũ và giữ nguyên lịch sử.
  3. Tạo hộ kèm chủ hộ (`HEAD`), thêm/rời thành viên, đổi chủ hộ, hủy lịch tương lai; gắn hộ vào căn `APARTMENT`/`PENTHOUSE` (chặn `KIOSK` và chặn chồng lấn 2 hộ cùng căn).
  4. `ACCOUNTANT` xem được toàn bộ danh sách/chi tiết nhưng bị chặn `403` trên mọi thao tác ghi; `PENDING_VERIFICATION` bị chặn `403`.

## 6. Kiểm chứng và DoD

Áp dụng [DoD](../testing.md#4-definition-of-done-của-increment):
- Toàn bộ chuỗi migration `V1`, `V3`–`V9` chạy sạch từ DB MySQL 8 trống, Hibernate `ddl-auto: validate` PASS.
- Bằng chứng chi tiết từng module:
  - Property: [docs/reviews/BM-006-property-units.md](../reviews/BM-006-property-units.md), `UnitLifecycleMySqlIntegrationTest`, `UnitOwnershipSecurityAndConcurrencyHttpTest`.
  - Residency: [docs/reviews/BM-008.md](../reviews/BM-008.md), [docs/reviews/BM-009.md](../reviews/BM-009.md), `HouseholdControllerIntegrationTest`, `HouseholdOccupancyIntegrationTest`.
  - Identity / Shared / Security: `PersonDirectoryTest`, `CurrentAccountTest`, `PageResponseTest`, `TimeConfigurationTest`.
- PR hợp nhất: **PR #6** (`c0a57fe`, `21/11`) và **PR #7** (`bb123d3`, `25/11`) đã merge vào `main`.

## 7. Theo dõi thay đổi phạm vi

| Thời điểm | Thay đổi | Lý do | Tác động Sprint Goal |
|---|---|---|---|
| `2026-11-14` | Bổ sung đợt refactor ranh giới module (`AGENTS.md` mục 7, `conventions.md` mục 8–10) và gộp `Property` + `Residency` vào cùng Sprint 2 thay vì 2 sprint tuần tự như `roadmap.md` cũ | Hai dev làm song song tốt, nhưng phát hiện trùng lặp `PageResponse`, `BUSINESS_ZONE`, actor check và import trực tiếp entity giữa module | Kéo dài thêm 4 ngày tích hợp (`21/11` → `25/11`) nhưng tạo nền kiến trúc sạch giúp Sprint 3 chạy được 5 track song song |
| `2026-11-17` | Thêm migration `V8` (closure audit cho ownership/responsibility) và `V9` (`residency_lock`) | Bịt các lỗ hổng concurrency & truy vết phát hiện khi tự review | Nâng cao độ tin cậy dữ liệu đúng DoD |

## 8. Sprint Review

- **Sprint Goal:** **Đạt 100%.**
- **Increment Done (đã merge `main` qua PR #7 ngày `25/11`):**
  - `BM-006`, `BM-007a..007d` (`property`, `V4`, `V5`, `V8`).
  - `BM-008`, `BM-009a..009d` (`residency`, `V6`, `V7`, `V9`).
  - Hạ tầng dùng chung `shared`, `security.CurrentAccount`, `identity.api.PersonDirectory`, `property.api.UnitLookup`, Swagger, kiểm thử MySQL thật.
- **Phần còn mở ghi nhận sau Review:**
  - `identity` còn thiếu API liệt kê tài khoản admin (`GET /api/v1/admin/accounts`), mở quyền đọc `Person` cho `ACCOUNTANT`, và một vài chuẩn hóa `ProblemDetail` (`401`/`403` codes) → bổ sung ngay đầu Sprint 3 (`30/11`).
  - Nhóm quyết định cho phép đưa Web Frontend (`frontend/`) vào cùng repo để phục vụ demo thực tế từ Sprint 3 (`BM-021`).

## 9. Sprint Retrospective

| Điều cần cải thiện | Hành động cụ thể | Người chịu trách nhiệm | Thời điểm xem lại |
|---|---|---|---|
| Nhánh tích hợp sống lâu dễ gây conflict khi nhiều người cùng sửa file dùng chung | Tuân thủ luật `conventions.md` mục 9: chỉ thêm contract mới trong `<module>.api` bằng commit riêng trước khi bên dùng gọi | Cả nhóm | Đầu Sprint 3 (`01/12`) |
| Cần mở rộng `PersonDirectory` và `CurrentAccount` cho `billing`/`collection` (`L-07` `USER`) và `AccountDirectory` cho `notification` | Bên cần gửi yêu cầu chữ ký sớm (B1/B2), người sở hữu `identity`/`property`/`residency` expose `.api` trước | `Le Quang Phuc`, `thanhnguyen4079`, `hunganh` | Giữa Sprint 3 (`04/12`) |
| Chưa có UI trực quan để stakeholder kiểm tra luồng nghiệp vụ | Bổ sung `BM-021` (Web Frontend trong `frontend/`) chạy song song với các module tài chính | `NhatMinh0311` | Cuối Sprint 3 |

## 10. Bàn giao sang sprint sau

- `main` tại `bb123d3` đã ổn định toàn bộ khối `BM-001..BM-009` với ranh giới `.api` rõ ràng.
- Các hợp đồng cần mở rộng đầu Sprint 3: `PropertyBillingLookup` (cho `billing`), `HouseholdLookup` & `ResidencyLookup` (cho `contribution`/`notification`), `PersonDirectory.getSummary/findSummariesByIds` & `AccountDirectory` & `CurrentAccount.ActiveAccount` (cho `billing`/`collection`/`notification`).
