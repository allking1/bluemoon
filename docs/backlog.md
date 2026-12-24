# Product Backlog BlueMoon

**Nguồn trạng thái công việc duy nhất của dự án (cập nhật 2026-12-19 theo `origin/main` `c77d648`).** Mọi trạng thái item được quản lý tại bảng dưới đây; chi tiết kế hoạch/kết quả từng đợt nằm ở [docs/sprints/](sprints/).

Product Goal và điểm mở: [domain.md](domain.md). DoD: [testing.md](testing.md). Lộ trình điều chỉnh theo thực tế: [roadmap.md](roadmap.md).

## 1. Danh sách có thứ tự và trạng thái hiện tại

| ID | Item / giá trị | Loại | Sprint | Ưu tiên | Trạng thái |
|---|---|---|---|---|---|
| BM-001 | Nền chạy ứng dụng, Flyway migration, môi trường test MySQL phục vụ hệ thống | Enabler | 1–2 | Cao | Done (`Le Quang Phuc`) |
| BM-002 | Đăng nhập bằng credential, lockout policy và nhận access JWT đúng quyền | Story | 1 (hardening S4) | Cao | Done (`Le Quang Phuc`, `hunganh`) |
| BM-003 | Duy trì/kết thúc phiên qua refresh rotation (`HttpOnly` cookie), reuse detection và logout | Story | 1 (hardening S4) | Cao | Done (`Le Quang Phuc`, `hunganh`) |
| BM-004 | Xem danh tính hiện tại và đổi mật khẩu theo policy vô hiệu phiên cũ | Story | 1 | Cao | Done (`Le Quang Phuc`) |
| BM-005 | Tự đăng ký account, duyệt xác minh cư dân, quản lý `Person` và tài khoản quản trị | Story | 1 (mở rộng S3–4) | Cao | Done (`Le Quang Phuc`, `hunganh`) |
| BM-006 | Tạo/tra cứu/cập nhật/kích hoạt tài sản (`Unit`) với dữ liệu hợp lệ | Story | 2 | Cao | Done (`thanhnguyen4079` — PR #7) |
| BM-007 | Quản lý quan hệ sở hữu, người chịu phí và chuyển nhượng theo ngày (`BM-007a..007d`) | Story (đã tách) | 2 | Cao | Done (`thanhnguyen4079` — PR #7, #13) |
| BM-008 | Quản lý hộ, thành viên, chủ hộ, đóng hộ và hủy lịch tương lai | Story | 2 | Cao | Done (`hunganh` — PR #7, #22) |
| BM-009 | Ghi nhận nơi ở và biến động cư trú có lịch sử (`BM-009a..009d`) | Story (đã tách) | 2 | Cao | Done (`hunganh` — PR #7, #22) |
| BM-010 | Cấu hình loại phí và đơn giá áp dụng theo khoảng hiệu lực | Story | 3–4 | Cao | Done (`thanhnguyen4079` — PR #15) |
| BM-011 | Lập hóa đơn theo kỳ từ dữ liệu snapshot hợp lệ (VND `HALF_UP`) | Story | 3–4 | Cao | Done (`thanhnguyen4079` — PR #15) |
| BM-012 | Xem chi tiết nghĩa vụ, số còn phải thu đúng quyền `L-07` và xuất Excel `.xlsx` | Story | 3–4 | Cao | Done (`thanhnguyen4079` — PR #15) |
| BM-013 | Ghi nhận thu phí thủ công, chống trùng `Idempotency-Key` và phân bổ biên nhận | Story | 3–4 | Cao | Done (`thanhnguyen4079` — PR #15) |
| BM-014 | `VOID` ghi thu nhập nhầm có dấu vết trong cùng transaction, không hoàn tiền | Story | 3–4 | Cao | Done (`thanhnguyen4079` — PR #15) |
| BM-015 | Mở và quản lý đợt đóng góp tự nguyện (`DRAFT → OPEN → CLOSED`) | Story | 3–4 | Trung bình | Done (`hunganh` — PR #15) |
| BM-016 | Ghi nhận đóng góp đúng đối tượng/đợt qua `HouseholdLookup` & `ContributionTargetValidator` | Story | 3–4 | Trung bình | Done (`hunganh` & `thanhnguyen4079` — PR #15) |
| BM-017 | API báo cáo thu, còn phải thu và đóng góp có thể đối chiếu (`reporting/`) | Story | 5 *(Proposed)* | Cao | Draft *(FE có trang tổng hợp tạm giới hạn 30 trang)* |
| BM-018 | API tra cứu/tổng hợp hộ và cư trú theo filter đã chốt (`reporting/`) | Story | 5 *(Proposed)* | Trung bình | Draft |
| BM-019 | Kịch bản dùng API tích hợp và hướng dẫn bàn giao | Enabler | 5 *(Proposed)* | Trung bình | Draft |
| BM-020 | Cấu hình triển khai production, hướng dẫn backup/restore và diễn tập kiểm chứng | Enabler | 4–5 | Trung bình | In Progress (`NhatMinh0311` — đã xong `deploy/` PR #23, còn diễn tập backup/restore & `create-admin.ps1`) |
| BM-021 | Giao diện Web cho toàn bộ API (`BM-021a` nền tảng/cư dân/căn/hộ; `BM-021b` tài chính/thông báo/báo cáo) | Story (đã tách) | 3–4 *(hardening S5)* | Cao | Done (`NhatMinh0311` — PR #8, #9, #16, #20, #26, #27) |
| BM-022 | Thông báo trong ứng dụng theo đối tượng và sự kiện liên module (`BM-022a..022c`) | Story (đã tách) | 3–4 | Trung bình | Done (`Le Quang Phuc`, `thanhnguyen4079`, `hunganh` — PR #18, #25) |
| BM-023 | Trợ lý Chatbot AI hỏi đáp quy tắc nghiệp vụ V1 & Luật Nhà ở VN qua Gemini (`BM-023a` Backend, `BM-023b` Web Widget) | Story (đã tách) | 3–4 | Trung bình | Done (`Ha Tien Khiem` — PR #11, #12, #19, #21, #24) *(lưu ý: nhánh/PR cũ từng ghi trùng mã `BM-022`, đã chuẩn hóa thành `BM-023`)* |
| BM-024 | Quản lý thẻ gửi xe theo hộ và tự tính phí gửi xe hàng tháng | Story | Chưa ước lượng | Cao | In Progress |

---

## 2. Acceptance & Bằng chứng kiểm chứng: Identity (`BM-001`..`BM-005`)

- **BM-001 — Nền thực thi (Done):**
  - Flyway migration `V1__create_identity.sql`, `V3__create_refresh_token_and_audit_log.sql` và toàn bộ chuỗi `V1`, `V3`–`V13` trên MySQL 8 với `ddl-auto: validate` (đã gỡ H2 từ Sprint 2).
  - Hạ tầng dùng chung `shared/` (`GlobalExceptionHandler`, `PageResponse`, `TimeConstants`/`Clock`), `security/` (`CurrentAccount`, `JwtTokenProvider`, `JwtAuthenticationFilter`, `SecurityConfig`), Swagger OpenAPI.
- **BM-002 — Đăng nhập (Done):**
  - Xác thực BCrypt `PasswordEncoder`, khóa bi quan `findByUsernameWithLock` chống race condition đếm `failed_login_count`, khóa tạm 15 phút sau 5 lần sai liên tiếp từ một IP (hoặc 50 lần cộng dồn trên cả tài khoản) và reset bộ đếm khi hết hạn khóa.
  - Access JWT `HS256` (15 phút, không có default secret trong code, kiểm tra tối thiểu 32 bytes), claim `sub`, `iss`, `aud`, `cv`, `fid`, `jti`, `iat`, `exp`.
- **BM-003 — Refresh và logout (Done):**
  - Refresh Token rotation (32-byte CSPRNG, lưu hash SHA-256 `BINARY(32)`, hạn tuyệt đối 7 ngày theo `family_id`), phát hiện reuse thu hồi toàn bộ family (`REUSE_DETECTED`).
  - Refresh token chỉ truyền qua cookie `HttpOnly` (`Path=/api/v1/auth`, cờ `Secure` cấu hình qua `AUTH_REFRESH_COOKIE_SECURE`), không trả trong JSON body `AuthResponse` (PR #25).
  - Logout đơn phiên (`/logout`) và đa phiên (`/logout-all` tăng `credentials_version`).
- **BM-004 — Danh tính hiện tại và đổi mật khẩu (Done):**
  - `GET /api/v1/auth/me`, `GET /api/v1/auth/me/capabilities` không lộ password hash; `POST /api/v1/auth/change-password` tăng `credentials_version` và thu hồi toàn bộ phiên cũ.
- **BM-005 — Tự đăng ký/duyệt & Quản lý cư dân/tài khoản (Done):**
  - Tự đăng ký (`PENDING_VERIFICATION`) tạo đơn xác minh đầu tiên và phát `VerificationSubmittedEvent`; duyệt xác minh liên kết 1-1 `Person`, cấp `USER`, chuyển `ACTIVE` và phát `VerificationApprovedEvent`.
  - Quản lý `Person` (`/api/v1/persons`, optimistic lock `version`, tìm kiếm theo tiền tố/chuỗi con `identityNumber`, chặn `dateOfBirth` tương lai theo `Asia/Ho_Chi_Minh`) và `/api/v1/admin/accounts` (hỗ trợ disable bằng JSON body hoặc query param).
  - Phân quyền kiểm tra trực tiếp tại tầng service qua `CurrentAccount`; cung cấp `identity.api.PersonDirectory` và `identity.api.AccountDirectory`.
  - Contract: [docs/api/identity.md](api/identity.md).

## 3. Acceptance & Bằng chứng kiểm chứng: Property và Residency (`BM-006`..`BM-009`)

- **BM-006 (`thanhnguyen4079` — Done, PR #7):**
  - Migration `V4__create_property_unit.sql`; API `/api/v1/units` (`DRAFT` → `ACTIVE`, khóa bất biến `unitType` và `billableAreaM2` sau `ACTIVE`, kiểm tra `version`, xóa cứng `DRAFT` kèm `UNIT_IN_USE`).
  - Cung cấp `property.api.UnitLookup`. Contract & bằng chứng: [docs/api/property.md](api/property.md), [docs/reviews/BM-006-property-units.md](reviews/BM-006-property-units.md).
- **BM-007 (`thanhnguyen4079` — Done, PR #7, #13, tách `BM-007a..007d`):**
  - Migration `V5__create_unit_ownership_and_billing_responsibility.sql` và `V8__add_closure_audit_to_ownership_and_responsibility.sql`.
  - Đầy đủ đồng sở hữu (`sharePercentage <= 100%`), đại diện chịu phí `OWNER` / `BUILDING_TENANT`, chuyển nhượng `[validFrom, validTo)` và `property.api.PropertyBillingLookup` (snapshot ngày 01 cho `billing`, khóa `FOR SHARE`).
- **BM-008 (`hunganh` — Done, PR #7, #22):**
  - Migration `V6__create_household_membership.sql`; quản lý hộ, thành viên, chủ hộ, rời thành viên, đổi chủ hộ, đóng hộ và hủy lịch tương lai.
  - Cung cấp `residency.api.HouseholdLookup` và `ResidencyLookup`. Contract & bằng chứng: [docs/api/residency.md](api/residency.md), [docs/reviews/BM-008.md](reviews/BM-008.md).
- **BM-009 (`hunganh` — Done, PR #7, #22, tách `BM-009a..009d`):**
  - Migration `V7__create_household_occupancy.sql` và `V9__add_residency_concurrency_locks.sql` (kèm `ResidencyDeadlockRetryExecutor` cho mọi thao tác ghi).
  - Nhận/chuyển/rời căn `APARTMENT`/`PENTHOUSE` `ACTIVE`, hủy lịch chưa hiệu lực và tra cứu lịch sử. Bằng chứng: [docs/reviews/BM-009.md](reviews/BM-009.md).

## 4. Acceptance & Bằng chứng kiểm chứng: Billing và Collection (`BM-010`..`BM-014`)

- **BM-010, BM-011, BM-012 (`thanhnguyen4079` — Done, PR #15 + `6ba5dd1`):**
  - Migration `V12__create_billing.sql`. Hỗ trợ đủ 4 phương pháp tính phí (`AREA_RATE`, `QUANTITY_RATE`, `FIXED`, `EXTERNAL_AMOUNT`), làm tròn VND `HALF_UP`, snapshot đầu vào ngày 01 của kỳ tháng.
  - Phát hành/hủy/thay thế hóa đơn đúng `L-08`, cư dân `USER` chỉ xem/tải hóa đơn của chính mình (`L-07`), xuất Excel `.xlsx` theo template, cung cấp `billing.api.BillingObligationGateway` và phát thông báo hệ thống khi phát hành hóa đơn.
  - Contract: [docs/api/billing.md](api/billing.md).
- **BM-013, BM-014 (`thanhnguyen4079` — Done, PR #15 + `6ba5dd1`):**
  - Migration `V13__create_collection.sql`. Ghi thu tiền mặt/chuyển khoản thủ công, chống trùng `Idempotency-Key` + SHA-256 `request_hash`, phân bổ nhiều biên nhận (phí + đóng góp), `VOID` hoàn đảo `paid_amount` trong cùng transaction giữ nguyên chứng từ (`L-10`, `L-11`) và phát thông báo hệ thống sau ghi thu.
  - Contract: [docs/api/collection.md](api/collection.md).

## 5. Acceptance & Bằng chứng kiểm chứng (`BM-015`..`BM-024`)

- **BM-015, BM-016 (`hunganh` & `thanhnguyen4079` — Done, PR #15 + `2744a7c`):**
  - Migration `V10__create_contribution_campaign.sql`. Vòng đời `DRAFT → OPEN → CLOSED`, khóa `FOR SHARE` qua `ContributionTargetValidator` & `HouseholdLookup` khi ghi thu ở `collection`, phát thông báo tự động khi mở đợt.
  - Contract & bàn giao: [docs/api/contribution.md](api/contribution.md), [docs/reviews/BM-016-collection-handover.md](reviews/BM-016-collection-handover.md).
- **BM-017 (`Draft` — ứng viên Sprint 5):** API báo cáo thu, còn phải thu và đóng góp trong `reporting/` đối chiếu về dữ liệu nguồn, xử lý rỗng/`VOID` và phân quyền. *(Hiện FE `ReportsPage.tsx` tổng hợp tạm phía client tối đa 30 trang / 3.000 dòng).*
- **BM-018 (`Draft` — ứng viên Sprint 5):** API tra cứu/tổng hợp hộ, nhân khẩu và cư trú theo ngày/trạng thái trong `reporting/`.
- **BM-019 (`Draft` — ứng viên Sprint 5):** Bộ kịch bản dùng API tích hợp bằng dữ liệu giả và hướng dẫn bàn giao khớp contract.
- **BM-020 (`In Progress` — `NhatMinh0311`, PR #23):** Đã có bộ triển khai production `deploy/` (4 container Docker Compose + Nginx + TLS + `create-admin.sh` + [deploy/README.md](../deploy/README.md)). Còn thiếu để đạt DoD: diễn tập backup/restore trên DB thử nghiệm kèm biên bản, hoàn thiện `deploy/create-admin.ps1` trên Windows và truyền `AUTH_REFRESH_COOKIE_SECURE=true` trong `docker-compose.tls.yml`.
- **BM-021 (`Done` — `NhatMinh0311`, PR #8, #9, #16, #20, #26, #27):** Giao diện Web React/Vite/TypeScript tại `frontend/` (hệ thiết kế C3, i18n VI/EN, auth cookie `HttpOnly` + Web Locks, đầy đủ màn hình Identity/Property/Residency/Billing/Collection/Contribution/Notification/Reports, đã gỡ mock API, có Playwright E2E). Một số điểm hardening nhỏ từ review FE (`RecordPaymentDialog` idempotency khi 5xx, xóa cache `lookups.ts` khi logout) đưa vào Sprint 5.
- **BM-022 (`Done` — `Le Quang Phuc`, `thanhnguyen4079`, `hunganh`, PR #18, #25):**
  - Migration `V11__create_notification.sql`; tách `BM-022a` (Inbox `/notifications/my/**`), `BM-022b` (quản lý/phát hành theo tầng/căn/hộ/role/tài khoản), `BM-022c` (sự kiện tự động `AFTER_COMMIT` + `dedup_key` batch cho xác minh, hóa đơn, ghi thu, đợt đóng góp).
  - Contract: [docs/api/notification.md](api/notification.md).
- **BM-023 (`Done` — `Ha Tien Khiem`, PR #11, #12, #19, #21, #24):**
  - Backend `/api/v1/chatbot/ask` (stateless, không đổi DB, tích hợp Gemini Free Tier, che PII CCCD/SĐT/email, rate limiter có dọn key inactive, kiến thức quy tắc V1 & Luật Nhà ở VN) và `ChatWidget` trên Web Frontend kèm nút mở rộng và cảnh báo AI.
  - Contract: [docs/api/chatbot.md](api/chatbot.md).
- **BM-024 (In Progress) — Thẻ và phí gửi xe**
  - Cư dân gửi hoặc rút đơn, quản lý xét duyệt hoặc cấp tại quầy, kế toán tra cứu. Hệ thống thông báo cho quản lý khi có đơn và cho người đứng đơn khi có quyết định.
  - Quản lý tạm khóa khi thẻ còn nợ phí quá hạn. Thẻ giữ biển số và số thẻ. Sau khi đã thu đủ phí gửi xe quá hạn, kế toán mở lại cùng thẻ nếu hộ còn đủ điều kiện. Lịch sử ghi người thao tác, thời điểm và lý do.
  - Khi xe ngừng gửi, quản lý kết thúc hiệu lực. Trước khi đóng hộ, xử lý hết đơn chờ và kết thúc các kỳ hiệu lực của thẻ, kể cả thẻ tạm khóa.
  - Phí lên hóa đơn căn theo số thẻ còn trong kỳ hiệu lực vào ngày 01 và theo người chịu phí của căn. Thẻ tạm khóa vẫn tính phí. Đơn chờ, bị từ chối hoặc đã rút không tính phí. Chỉ báo thiếu đơn giá nếu loại xe đó có số lượng lớn hơn 0.
  - Migration V14, V15 và V18. Xem [nghiệp vụ](domain.md#bm-024--thẻ-và-phí-gửi-xe) và hợp đồng [Residency](api/residency.md), [Billing](api/billing.md), [Notification](api/notification.md).
- **VietQR Payment Requests (`V16__create_payment_request.sql`, `V17__unique_active_bank_reference.sql`):** Đã triển khai trên `main`; cập nhật hardening theo [ADR-001](decisions/ADR-001-full-audit-and-refactor.md) (bắt buộc `bankReference` khi duyệt, khóa `lockOpenByInvoiceId`, dọn `PaymentRequestsTab`).

## 6. Kiểm chứng tích hợp mới nhất trên `main`

- `.\mvnw.cmd verify` trên DB MySQL 8.4 trống `bluemoon_test` (Flyway 16 migrations `V1`, `V3`–`V17` + Hibernate `ddl-auto: validate`): **499/499 tests PASS** (`BUILD SUCCESS`, nhánh `refactor/full-audit-hardening`, [ADR-001](decisions/ADR-001-full-audit-and-refactor.md)).
- Frontend: `npm run lint` (`oxlint`: 0 cảnh báo, 0 lỗi), `npm run build` (`tsc -b && vite build`) PASS; thêm Playwright E2E (PR #27).

## 7. Refine và cập nhật

Mỗi item trước khi Ready cần actor/value, acceptance cụ thể, quyết định liên quan, phạm vi API/schema, phụ thuộc và ước lượng của Developers. Trạng thái chính thức luôn cập nhật tại file này sau khi PR được merge vào `main` theo [agile.md](agile.md) và [CONTRIBUTING.md](../CONTRIBUTING.md).
