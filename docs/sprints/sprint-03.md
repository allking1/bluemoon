# Sprint 3 - Tài chính Lõi, Thông báo, Trợ lý AI và Web Giai đoạn 1

## 1. Thông tin

- **Trạng thái kế hoạch:** Closed
- **Ngày bắt đầu / kết thúc và cadence:** `2026-11-26` – `2026-12-12` (2 tuần)
- **Product Owner / Scrum Master:** Hồ Sỹ Toàn (`allking1`)
- **Developers tham gia:** 5 Developers chạy song song 5 track (`NhatMinh0311`, `Le Quang Phuc`, `hunganh`, `thanhnguyen4079`, `Ha Tien Khiem`)
- **Capacity, ngày vắng và phụ thuộc môi trường:** MySQL 8 (`bluemoon_test`), Node 24/Vite (cho `frontend/`), `GEMINI_API_KEY` (tùy chọn cho `chatbot/`). Phụ thuộc nền `BM-001..BM-009` đã merge ở PR #7.
- **Nguồn trạng thái item:** [backlog.md](../backlog.md)

## 2. Sprint Goal

Người dùng sử dụng được giao diện Web cho các nghiệp vụ đã có (định danh, căn hộ, sở hữu, hộ/cư trú); đồng thời nhóm hoàn thiện song song toàn bộ động cơ lõi phía Backend gồm lập phí (`billing`), ghi thu/VOID (`collection`), đợt đóng góp (`contribution`), thông báo in-app (`notification`) và API trợ lý hỏi đáp quy tắc (`chatbot`).

## 3. Phạm vi được chọn trong Planning

| Backlog ID | Hành vi/kết quả | Acceptance / phụ thuộc | Ước lượng nhóm | Owner |
|---|---|---|---|---|
| BM-021a (Web GĐ1) | Dựng ứng dụng Web React/Vite (`frontend/`), Design System C3, i18n VI/EN, Auth cookie `HttpOnly` + Web Locks, màn hình Identity/Property/Residency | Phụ thuộc API `BM-001..BM-009`; [frontend/README.md](../../frontend/README.md) | Chưa dùng story point | `NhatMinh0311` |
| BM-010, BM-011, BM-012 | Loại phí/đơn giá `[validFrom, validTo)`, lập hóa đơn tháng theo snapshot ngày 01 (VND `HALF_UP`), phát hành/hủy/thay thế, lọc quyền `L-07` cho `USER` và `BillingObligationGateway` | O-08, L-04, L-07..L-09; phụ thuộc `PropertyBillingLookup`, `PersonDirectory`; [billing.md](../api/billing.md) | Chưa dùng story point | `thanhnguyen4079` |
| BM-013, BM-014, BM-016b | Ghi thu tiền mặt/chuyển khoản chống trùng (`Idempotency-Key` + SHA-256), phân bổ nhiều biên nhận (phí + đóng góp), `VOID` hoàn đảo nợ trong cùng transaction | O-09, L-10, L-11; phụ thuộc `BillingObligationGateway`, `ContributionTargetValidator`; [collection.md](../api/collection.md) | Chưa dùng story point | `thanhnguyen4079` |
| BM-015, BM-016a | Vòng đời đợt đóng góp tự nguyện `DRAFT → OPEN → CLOSED` (`V10`), `HouseholdLookup` (`FOR SHARE`) và `ContributionTargetValidator` cho `collection` | L-12, `residency.api`; [contribution.md](../api/contribution.md) | Chưa dùng story point | `hunganh` |
| BM-022 (`022a..022c`) | Hộp thư thông báo cá nhân (`/notifications/my/**`), quản trị/phát hành theo tầng/căn/hộ/role/tài khoản, `NotificationPublisher` & listener sự kiện xác minh (`dedup_key`) | O-13; phụ thuộc `AccountDirectory`, `UnitLookup`, `ResidencyLookup`; [notification.md](../api/notification.md) | Chưa dùng story point | `Le Quang Phuc` |
| BM-023a *(nhánh/PR ghi `BM-022`)* | Backend API `/api/v1/chatbot/ask` tích hợp Gemini (Free Tier), che PII (CCCD/SĐT/email), rate limiter theo user & toàn cục | Phụ thuộc `CurrentAccount.requireActive()`; [chatbot.md](../api/chatbot.md) | Chưa dùng story point | `Ha Tien Khiem` |

- **Ngoài phạm vi Sprint 3:** Giao diện Web cho khối Tài chính/Thông báo/Báo cáo (`BM-021b`), xuất Excel hóa đơn (`BM-012` mở rộng), tích hợp sự kiện `billing`/`collection`/`contribution` → `notification`, triển khai production Docker Compose (`BM-020`), Reporting Backend (`BM-017`/`BM-018`).

## 4. Kế hoạch thực hiện

Triển khai theo **5 Track song song** sau khi chốt nhanh các contract `.api` đầu sprint (`01/12`–`04/12`):

1. **Track 1 — Web Frontend GĐ1 (`NhatMinh0311`, `26/11`–`01/12`):**
   - Cập nhật tài liệu cho phép `frontend/` trong repo (**PR #8**, `26/11`).
   - Dựng khung Vite/React/TypeScript, `DESIGN.md`, dev Docker Compose, Auth client và toàn bộ màn hình Identity/Property/Residency (**PR #9**, `01/12`).
2. **Track 2 — Identity mở rộng & Notification (`Le Quang Phuc`, `30/11`–`05/12`):**
   - Hoàn thiện `GET /api/v1/admin/accounts`, `GET /api/v1/auth/me/capabilities`, mở quyền `ACCOUNTANT` đọc `Person`, chuẩn hóa `401`/`403` `ProblemDetail` (`23e7505`..`17fba40`).
   - Mở rộng `PersonDirectory` (`getSummary`/`findSummariesByIds`) + `CurrentAccount.ActiveAccount` (`18b9cbb`), expose `AccountDirectory` & verification events (`c74b3ff`, `762081e`).
   - Xây dựng toàn bộ module `notification` và test MySQL (`bd4f74d`..`2fb413a`).
3. **Track 3 — Contribution & Residency Lookups (`hunganh`, `01/12`):**
   - Expose `residency.api.HouseholdLookup` (`778e293`) và `ResidencyLookup` (`4ca207a`).
   - Triển khai `BM-015` (`V10__create_contribution_campaign.sql`) và `BM-016a` (`ContributionTargetValidator`, `4afe63e`).
4. **Track 4 — Billing & Collection (`thanhnguyen4079`, `01/12`–`08/12`):**
   - Expose `property.api.PropertyBillingLookup` (`894cdcf`..`693ca84`) và `UnitLookup` mở rộng cho notification (`2aa945e`).
   - Triển khai trọn bộ `billing` (`BM-010..012`, `6e5a99b`..`6c48cf9`) và `collection` (`BM-013`, `BM-014`, `BM-016b`, `8a395da`..`3323b6a`).
   - Nối B1 (`PersonDirectory`) & B2 (`CurrentAccount` cho `USER` theo `L-07`) (`dc78cd0`..`f91fe66`).
5. **Track 5 — Chatbot Backend (`Ha Tien Khiem`, `30/11`–`12/12`):**
   - Cấu hình `bluemoon.chatbot` không default secret, triển khai `ChatbotController`/`ChatbotService`/`GeminiClient`/`ChatInputSanitizer`/`ChatbotRateLimiter` và test (**PR #11**, `12/12`).

## 5. Acceptance và demo

- **Demo 1 (Web GĐ1 trên `main`):** Đăng nhập trên trình duyệt (`bluemoon` dev compose), quản lý Person/Unit/Ownership/Household/Occupancy, tự đăng ký & duyệt xác minh mà không lưu access token ở `localStorage`.
- **Demo 2 (Chatbot API trên `main`):** Tài khoản `ACTIVE` gọi `POST /api/v1/chatbot/ask` nhận câu trả lời đúng quy tắc V1; chuỗi CCCD/SĐT/email bị che trước khi gửi sang Gemini; tài khoản `PENDING_VERIFICATION` bị chặn `403`.
- **Demo 3 (Các nhánh lõi Tài chính & Notification sẵn sàng tích hợp):** Cấu hình đơn giá → lập hóa đơn tháng → ghi thu nhiều lần + chống trùng `Idempotency-Key` → `VOID` hoàn đảo nợ → phát thông báo theo tầng/căn/hộ/role trên MySQL thật.

## 6. Kiểm chứng và DoD

Áp dụng [DoD](../testing.md#4-definition-of-done-của-increment):
- Đã merge lên `main` trong Sprint 3: **PR #8** (`490efc9`), **PR #9** (`c9d0a95` — Web GĐ1), **PR #11** (`bade84d` — Chatbot API), cùng loạt commit mở rộng `identity`/`security`/`shared` (`23e7505`..`17fba40`).
- Các nhánh `billing`, `collection`, `contribution`, `notification` đã hoàn tất code, API contract (`docs/api/{billing,collection,contribution,notification}.md`) và bộ test unit/HTTP/MySQL độc lập, sẵn sàng bước vào đợt hợp nhất đầu Sprint 4.

## 7. Theo dõi thay đổi phạm vi

| Thời điểm | Thay đổi | Lý do | Tác động Sprint Goal |
|---|---|---|---|
| `2026-11-26` | Bổ sung `BM-021` (Web Frontend trong repo) và gộp `Billing` + `Collection` + `Contribution` + `Notification` + `Chatbot` chạy song song trong cùng Sprint 3 | Nhóm có 5 Dev với chuyên môn bổ sung nhau (FE, AI/Chatbot, 3 BE); kiến trúc `.api` của Sprint 2 cho phép tách song song an toàn | Tăng tốc độ giao giá trị gấp ~2 lần so với dự báo tuần tự trong `roadmap.md` |
| `2026-11-30` | Phát sinh trùng mã backlog **`BM-022`** giữa Notification (`Phuc`) và Chatbot (`Ha Tien Khiem`) | Hai thành viên tạo nhánh song song cùng thời điểm chưa giữ số ID trên `backlog.md` | Không ảnh hưởng code; chuẩn hóa lại mã **`BM-023`** cho Chatbot khi đồng bộ tài liệu |
| `2026-12-05` | Phát sinh trùng số migration `V10` giữa `contribution` (`V10__create_contribution_campaign.sql`) và `notification` (`V10__create_notification.sql`) | Hai nhánh độc lập cùng lấy số kế tiếp từ `V9` trước khi merge vào `main` | Đánh dấu để đổi số tuần tự `V10`–`V13` khi hợp nhất ở Sprint 4 |

## 8. Sprint Review

- **Sprint Goal:** **Đạt phần lớn** — Web GĐ1 (PR #9) và Chatbot API (PR #11) đã merge `main`; 4 module lõi `billing`, `collection`, `contribution`, `notification` đã hoàn thành code + test MySQL trên nhánh riêng, chờ ghép số migration và merge `main`.
- **Phần chưa hợp nhất lên `main` cuối Sprint 3 (chuyển sang đầu Sprint 4):**
  - Merge PR #13 (`PropertyBillingLookup`), PR #15 (`collection` + `billing` + `contribution`), PR #18 (`notification`) và đánh lại số migration `V10`–`V13`.
  - Xuất Excel hóa đơn (`BM-012`), Web GĐ2 (`BM-021b`), tích hợp sự kiện `billing`/`collection`/`contribution` → `notification`.

## 9. Sprint Retrospective

| Điều cần cải thiện | Hành động cụ thể | Người chịu trách nhiệm | Thời điểm xem lại |
|---|---|---|---|
| Trùng số migration Flyway (`V10`) và trùng mã backlog (`BM-022`) khi 5 người chạy song song | Giữ số migration & ID backlog sớm trên `main`; trước merge kiểm tra thứ tự `V1..V13` trên DB trống | `Le Quang Phuc`, `allking1` | Đầu Sprint 4 (`17/12`) |
| Các nhánh lõi sống hơn 1 tuần gây áp lực tích hợp cuối kỳ | Hợp nhất toàn bộ nhánh backend lên `main` sớm trong nửa đầu Sprint 4 để FE gỡ mock API ngay | `thanhnguyen4079`, `hunganh`, `Le Quang Phuc` | Giữa Sprint 4 (`17/12`) |
| Cần 1 vòng Code Review tổng thể (Backend + Frontend) về bảo mật, concurrency và chuẩn REST | Thực hiện review toàn repo sau khi hợp nhất đủ module, sửa dứt điểm các lỗi Critical/Required trước bàn giao | Cả nhóm | Cuối Sprint 4 (`19/12`) |

## 10. Bàn giao sang sprint sau

- Toàn bộ 4 nhánh `billing`, `collection`, `contribution`, `notification` hoàn chỉnh code/test, bàn giao sang đầu Sprint 4 để hợp nhất migration `V10..V13` lên `main`.
- Web Frontend GĐ1 đã sẵn khung thiết kế/i18n/Auth, sẵn sàng mở rộng màn hình tài chính, thông báo, báo cáo và chatbot widget ở Sprint 4.
