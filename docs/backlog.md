# Product Backlog BlueMoon

**Nguồn trạng thái công việc duy nhất trong bộ tài liệu v0.2.** Trạng thái từng item được ghi trong bảng dưới đây. Sprint bên dưới là dự báo, không phải phạm vi đã cam kết.

Product Goal và điểm mở: [domain.md](domain.md). DoD: [testing.md](testing.md). Developers chia nhỏ/ước lượng sau khi refine; chưa có story point, velocity hoặc owner được tự gán.

## 1. Danh sách có thứ tự ban đầu

| ID | Item / giá trị | Loại | Sprint dự báo | Ưu tiên đề xuất | Trạng thái |
|---|---|---|---|---|---|
| BM-001 | Nền chạy ứng dụng, migration, MySQL/H2 test phục vụ Identity | Enabler | 1 | Cao | Implemented / Verified |
| BM-002 | Đăng nhập bằng credential và nhận access JWT đúng quyền | Story | 1 | Cao | Implemented / Verified |
| BM-003 | Duy trì/kết thúc phiên qua refresh rotation và logout | Story | 1 | Cao | Implemented / Verified |
| BM-004 | Xem danh tính hiện tại và đổi mật khẩu theo policy | Story | 1 | Cao | Implemented / Verified |
| BM-005 | Tự đăng ký account và xử lý trạng thái chờ duyệt | Story | 1 | Cao | Implemented / Verified |
| BM-006 | Tạo/tra cứu/cập nhật tài sản với dữ liệu hợp lệ | Story | 2 | Cao | In Review (`thanhnguyen4079`) |
| BM-007 | Quản lý quan hệ sở hữu và chuyển nhượng theo ngày (`BM-007a..007d`) | Story (đã tách 007a..007d) | 2 | Cao | In Review (`thanhnguyen4079`) |
| BM-008 | Quản lý hộ, người/thành viên và chủ hộ | Item cần chia nhỏ | 3 | Cao | In Review: đang tạo PR; chưa merge |
| BM-009 | Ghi nhận nơi ở và biến động cư trú có lịch sử (`BM-009a..009d`) | Story (đã tách 009a..009d) | 3 | Cao | In Review; chưa merge |
| BM-010 | Cấu hình loại phí/policy áp dụng có hiệu lực | Story | 4 | Cao | In Review (`thanhnguyen4079` - chờ merge PR) |
| BM-011 | Lập hóa đơn theo kỳ từ dữ liệu hợp lệ | Story | 4 | Cao | In Review (`thanhnguyen4079` - chờ merge PR) |
| BM-012 | Xem chi tiết nghĩa vụ và số còn phải thu đúng quyền | Story | 4 | Cao | In Review (`thanhnguyen4079` - chờ merge PR) |
| BM-013 | Ghi nhận thu phí thủ công và phân bổ/biên nhận | Story | 5 | Cao | In Review (`thanhnguyen4079` - chờ contribution & billing merge main) |
| BM-014 | VOID ghi thu nhập nhầm có dấu vết, không hoàn tiền | Story | 5 | Cao | In Review (`thanhnguyen4079` - chờ contribution & billing merge main) |
| BM-015 | Mở và quản lý đợt đóng góp tự nguyện | Story | 6 | Trung bình | In Review (`hunganh`) |
| BM-016 | Ghi nhận đóng góp đúng đối tượng/đợt | Story | 6 | Trung bình | In Review (`thanhnguyen4079` & `hunganh` - chờ contribution & billing merge main) |
| BM-017 | Báo cáo thu, còn phải thu và đóng góp có thể đối chiếu | Story | 7 | Cao | Draft |
| BM-018 | Tra cứu/tổng hợp hộ và cư trú theo filter đã chốt | Story | 7 | Trung bình | Draft |
| BM-019 | Kịch bản dùng API tích hợp và hướng dẫn bàn giao | Enabler | 7 | Trung bình | Draft |
| BM-020 | Hướng dẫn triển khai/backup/restore tối thiểu đã kiểm chứng | Enabler | 7 | Trung bình | Draft |
| BM-021 | Giao diện web cho các API đã có (identity, property, residency) | Story | — | Cao | In Review (`NhatMinh0311`) |
| BM-022 | Thông báo trong ứng dụng theo đối tượng và sự kiện (`BM-022a..022c`) | Story (đã tách 022a..022c) | — | Trung bình | Implemented / In Review (`Phuc`) |

BM-007/BM-008/BM-009 chưa đủ nhỏ để mặc định đưa nguyên item vào sprint. Phải tách thành các hành vi độc lập, ví dụ xem sở hữu -> ghi nhận -> chuyển nhượng; không tách kiểu entity sprint này, service sprint sau.

## 2. Acceptance & Bằng chứng kiểm chứng: Identity

**BM-001 - Nền thực thi (Done)**

- Cơ chế database migration chuẩn qua Flyway: `V1__create_identity.sql` và `V3__create_refresh_token_and_audit_log.sql`.
- Cơ chế test cô lập bằng in-memory H2 với profile `test` (`application.yaml` test).
- Kết quả kiểm chứng: `mvnw clean verify` build thành công, 40/40 test pass, repackage JAR thành công.

**BM-002 - Đăng nhập (Done)**

- Đăng nhập kiểm tra password bằng BCrypt `PasswordEncoder`.
- Lockout policy: Khóa tài khoản 15 phút sau 5 lần nhập sai liên tiếp.
- Cấp HMAC SHA-256 access JWT với các claim: `sub`, `iss`, `aud`, `cv` (credentials version), `fid` (family id), `jti`, `iat`, `exp` (15 phút).
- Xử lý lỗi tập trung qua RFC 7807/9457 `ProblemDetail` (401 Unauthorized / 423 Locked).

**BM-003 - Refresh và logout (Done)**

- Refresh Token rotation: sinh 32-byte CSPRNG token, mã hóa SHA-256 trước khi lưu DB.
- Phân nhóm phiên qua `family_id` với hạn tuyệt đối 7 ngày (`ck_refresh_token_lifetime`).
- Phát hiện tái sử dụng (Reuse Detection): khi token đã `REVOKED` hoặc `USED` bị gửi lại, lập tức thu hồi toàn bộ `family_id` (`REUSE_DETECTED`).
- Logout đơn phiên: thu hồi refresh token hiện tại.
- Logout tất cả phiên (`/logout-all`): tăng `credentials_version` của `UserAccount` và thu hồi toàn bộ token còn hiệu lực, vô hiệu hóa ngay cả access token chưa hết hạn.

**BM-004 - Danh tính hiện tại và đổi mật khẩu (Done)**

- `GET /api/v1/auth/me`: trả `UserProfileResponse` an toàn, không lộ password hash, nạp thông tin hồ sơ cư dân `Person` nếu đã liên kết.
- `POST /api/v1/auth/change-password`: xác thực mật khẩu cũ, cập nhật BCrypt hash mới, tăng `credentials_version` và thu hồi toàn bộ refresh token nhằm đăng xuất các thiết bị khác.

**BM-005 - Tự đăng ký/duyệt & Quản lý cư dân/tài khoản (Done)**

- Tự đăng ký (`POST /api/v1/auth/register`): tạo tài khoản với trạng thái `PENDING_VERIFICATION`, không cấp role tin cậy, không tự gán `Person`.
- Gửi yêu cầu xác minh (`POST /api/v1/verification-requests`): cư dân gửi số CMND/CCCD và thông tin đối chiếu kèm ảnh giấy tờ.
- ADMIN duyệt/từ chối xác minh (`POST /approve`, `POST /reject`):
  - Khi duyệt: tìm hoặc tạo `Person`, liên kết 1-1 với `UserAccount`, cấp quyền `ROLE_USER`, chuyển tài khoản sang `ACTIVE`.
  - Ghi vết thao tác đầy đủ vào `audit_log`.
- Quản lý cư dân (`/api/v1/persons`): CRUD, tìm kiếm CMND/CCCD cho `ROLE_MANAGER` và `ROLE_ADMIN`.
- Quản trị tài khoản (`/api/v1/admin/accounts`): gán/hủy role, vô hiệu hóa/kích hoạt tài khoản và tăng `credentials_version` để thu hồi token.

## 3. Acceptance draft: Property và Residency

**BM-006 (`thanhnguyen4079` - In Review):**
- Migration `V4__create_property_unit.sql` tạo bảng `unit` với các ràng buộc UNIQUE/CHECK/FK theo L-01/L-04; không seed danh sách căn hộ thật.
- API `/api/v1/units`: tạo `DRAFT`, xem chi tiết, tìm kiếm/lọc phân trang (`unitCode`, `floorNumber`, `unitType`, `status`), cập nhật qua `UpdateUnitRequest` (kiểm tra `version` chống ghi đè `409 UNIT_VERSION_CONFLICT`; `DRAFT` sửa toàn bộ; `ACTIVE` chỉ sửa `unitCode` và `floorNumber`, giữ bất biến `unitType` và `billableAreaM2`), validation `unitCode` `[A-Z0-9_-]{1,40}` và `floorNumber` `-5..200`, xóa cứng khi còn `DRAFT` (`409 UNIT_IN_USE` nếu có tham chiếu), kích hoạt sang `ACTIVE` khi có diện tích dương.
- Phân quyền qua `SecurityPropertyActor`: `ROLE_MANAGER` (`ACTIVE`) cho thao tác ghi, `ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT` (`ACTIVE`) cho thao tác đọc; cung cấp `property.api.UnitLookup.findSummary(unitId)` (giữ tạm `UnitService.findSummary` `@Deprecated` trong giai đoạn chuyển tiếp) cho module khác.
- Bằng chứng kiểm chứng: [docs/reviews/BM-006-property-units.md](reviews/BM-006-property-units.md) và [docs/api/property.md](api/property.md).

**BM-007 (`thanhnguyen4079` - In Review, đã tách `BM-007a..007d`):**
- Migration `V5__create_unit_ownership_and_billing_responsibility.sql` tạo `unit_ownership` và `billing_responsibility` theo khoảng hiệu lực nửa mở `[validFrom, validTo)`; migration `V8__add_closure_audit_to_ownership_and_responsibility.sql` bổ sung `closed_by_account_id` và `closed_at`.
- **BM-007a:** Ghi nhận, xem danh sách/chi tiết (`POST/GET /api/v1/units/{unitId}/ownerships`, `GET .../ownerships/{ownershipId}`) và đóng kỳ sở hữu (`POST .../ownerships/{ownershipId}/close`), hỗ trợ đồng sở hữu nhiều `Person`, kiểm tra tổng `sharePercentage` tại từng mốc biên (L-02).
- **BM-007b:** Gán, xem danh sách/chi tiết (`POST/GET /api/v1/units/{unitId}/billing-responsibilities`, `GET .../billing-responsibilities/{responsibilityId}`) và đóng kỳ đại diện chịu phí hoặc `BUILDING_TENANT` (`POST .../billing-responsibilities/{responsibilityId}/close`); đảm bảo mỗi căn tối đa 01 người chịu phí tại một ngày, `OWNER` khớp khoảng sở hữu, `BUILDING_TENANT` bắt buộc có `evidenceRef` và không chồng lấn với sở hữu (L-03).
- **BM-007c:** Chuyển nhượng quyền sở hữu theo ngày (`POST /api/v1/units/{unitId}/ownerships/transfer`), chặn chuyển nhượng lùi ngày nếu đã có sở hữu hoặc kỳ chịu phí bắt đầu `>= transferDate` (`INVALID_TRANSFER_DATE`), đóng bản ghi cũ bằng `validTo = transferDate` kèm `closed_by_account_id`/`closed_at` (`saveAndFlush` trước khi thêm bản mới) và giữ nguyên lịch sử; kiểm chứng bằng test MySQL biên ngày/V5-V8, HTTP quyền và concurrency.
- **BM-007d:** Cung cấp `UnitOwnershipService.findBillingRecipientForMonth(unitId, billingMonth)` / `findBillingRecipientAt(unitId, effectiveDate)` lấy snapshot người chịu phí và diện tích tại ngày `01` của kỳ tháng (L-04) cho `billing`.

**BM-008:** quản lý hộ/thành viên/chủ hộ theo O-04/O-07; không sinh nhiều bản sao người cho các vai trò; không xem chủ hộ là chủ sở hữu. Phạm vi đã chốt gồm tạo/xem hộ, xem lịch sử, thêm/rời MEMBER, đổi HEAD trong cùng hộ, đóng hộ và hủy lịch rời/đổi HEAD chưa có hiệu lực theo [contract](api/residency.md). [Báo cáo và bằng chứng](reviews/BM-008.md). Nơi ở và gắn căn thuộc BM-009.

**BM-009:** ghi nhận/chuyển/rời căn ở chính cho hộ, hủy lịch chưa hiệu lực có dấu vết và tra cứu lịch sử đúng ngày; mỗi hộ và mỗi căn tối đa một quan hệ ở chính tại cùng thời điểm. Chỉ áp dụng cho `APARTMENT`/`PENTHOUSE` đang `ACTIVE`; ngày hiệu lực có thể ở quá khứ hoặc tương lai nếu không chồng lấn. Phải rời căn trước khi đóng hộ. Không sửa sở hữu khi chỉ thay đổi cư trú. Tạm trú/tạm vắng chưa thuộc phạm vi đã chốt.

- **BM-009a:** Nhận căn ở chính cho hộ với `validFrom`, kiểm tra loại/trạng thái căn, ngày bắt đầu hộ và lịch hộ/căn chồng lấn.
- **BM-009b:** Chuyển căn và rời căn theo `[validFrom, validTo)` trong một transaction; giữ khoảng cũ và không đụng đến sở hữu.
- **BM-009c:** Tra cứu lịch sử theo hộ/căn, lọc ngày hiệu lực và phân trang; đóng hộ chỉ khi không còn khoảng cư trú qua ngày đóng.
- **BM-009d:** Hủy lịch nhận/chuyển/rời chưa hiệu lực theo thứ tự ngược của chuỗi thay đổi, giữ dấu vết đặt/hủy. [Contract](api/residency.md#bm-009--căn-ở-chính-của-hộ); [bằng chứng](reviews/BM-009.md).

## 4. Acceptance draft: Billing và Collection

**BM-010:** cấu hình policy có đơn vị, đối tượng áp dụng và hiệu lực; sai/thiếu cấu hình không được biến thành phí 0 ngầm định; thay đổi policy không ghi đè số đã phát hành.

**BM-011:** hóa đơn tính từ dữ liệu/rate/ngày chốt hợp lệ với `BigDecimal` và rounding đã xác nhận; lưu đủ snapshot cần giải thích kết quả; retry/đồng thời không tạo trùng nghĩa vụ theo policy.

**BM-012:** USER chỉ xem invoice ghi cho Person đã xác minh của mình theo L-07, nhân viên theo quyền công việc. Số còn phải thu đối chiếu được; không tin tổng từ client; chủ mới/người nộp thay không tự xem invoice của chủ cũ.

**BM-013:** khoản thu có phương thức, số tiền, đối tượng và người ghi nhận tin cậy; biên nhận/phân bổ đúng O-09; retry/double submit không làm tăng tiền hai lần. Trạng thái thu hiển thị nhất quán với billing.

**BM-014:** chỉ người có quyền VOID khoản ghi thu nhập nhầm; nguồn và tổng hợp thay đổi cùng transaction, giữ actor/time/reason, không hard-delete hoặc thay tiền invoice đã phát hành. Không triển khai refund/prepayment hay giảm nợ sau thu ở V1.

## 5. Acceptance draft: Contribution và Reporting

**BM-015 (`hunganh` - In Review):** tạo/quản lý đợt có mục đích/thời gian/trạng thái hợp lệ; không chuyển đóng góp tự nguyện thành phí bắt buộc. Đã triển khai migration `V10__create_contribution_campaign.sql` và đầy đủ API `/api/v1/contribution-campaigns` (tạo nháp, sửa nháp kiểm tra `version`, tìm kiếm/lọc phân trang, xem chi tiết, mở `DRAFT → OPEN`, đóng `OPEN → CLOSED`) theo [contract Contribution](api/contribution.md#bm-015--quản-lý-đợt-đóng-góp-tự-nguyện).

**BM-016 (`hunganh` - In Progress, chờ tích hợp `collection`):** ghi nhận cho đúng đợt/đối tượng, có nguồn tiền/biên nhận theo contract được chọn; tổng contribution không đếm cùng giao dịch hai lần; người chưa đóng không tự phát sinh công nợ. Đã hoàn thành phần tra cứu hiệu lực hộ `[startedOn, closedOn)` (gồm `findEligibilityOn` và `findEligibilityOnForShare` dùng `Propagation.MANDATORY` khóa `FOR SHARE` tuần tự hóa với đóng hộ) qua `residency.api.HouseholdLookup` ([contract Residency](api/residency.md#hợp-đồng-liên-module-residencyapi-bm-016)) và hợp đồng kiểm tra đợt/hộ `contribution.api.ContributionTargetValidator` ([contract Contribution](api/contribution.md#bm-016--hợp-đồng-liên-module-contributionapi-cho-collection), [bàn giao Collection](reviews/BM-016-collection-handover.md)); phần tạo `payment`/`receipt`, chống ghi trùng, `VOID` và chốt quy tắc đóng hộ lùi ngày sau khi khoản thu đã commit (OPEN) còn chờ phối hợp với module `collection`.

**BM-017:** filter kỳ/ngày nhận tiền/trạng thái được định nghĩa; tổng có thể đối chiếu về dữ liệu nguồn, xử lý dữ liệu rỗng/hủy đúng; quyền báo cáo không lộ dữ liệu ngoài phạm vi.

**BM-018:** filter và tiêu chí đếm hộ/người/cư trú có định nghĩa theo ngày/trạng thái; kiểm tra quyền và dữ liệu rỗng; không suy người có tài khoản đều là cư dân.

**BM-019:** API client/kịch bản minh họa dùng dữ liệu giả, chạy được từ hướng dẫn và khớp contract; demo tích hợp không thay test bắt buộc từng sprint. Không xây frontend trong item này.

**BM-020:** hướng dẫn cấu hình, migration, secret, backup và restore phù hợp môi trường thực; diễn tập trên DB thử nghiệm và ghi kết quả trước khi tuyên bố sẵn sàng vận hành. Không tự deploy/public hệ thống chỉ vì có tài liệu.

**BM-022 (`Phuc` - Implemented / In Review, đã tách `BM-022a..022c`):**
- Migration `V10__create_notification.sql` tạo `notification_message`, `notification_message_target`, `notification_recipient`.
- **BM-022a:** Hộp thư cá nhân (`/api/v1/notifications/my/**`); chỉ tài khoản `ACTIVE` được truy cập inbox, đếm chưa đọc và đánh dấu đã đọc (idempotent, chống IDOR trả `404`); tài khoản `PENDING_VERIFICATION` tiếp tục xem trạng thái đơn xác minh tại `/api/v1/verification-requests/my`.
- **BM-022b:** Quản lý và phát hành thông báo thủ công (`/api/v1/notifications/**`) dành cho tài khoản `ACTIVE` có role `ADMIN`, `MANAGER` hoặc `ACCOUNTANT`; hỗ trợ tạo/sửa/xóa `DRAFT` (kiểm tra `version`, `PESSIMISTIC_WRITE` khi phát hành) và phát hành theo bộ lọc tầng, căn, hộ, role, danh sách tài khoản hoặc toàn bộ tài khoản `ACTIVE` qua `AccountDirectory` (`identity.api`), `UnitLookup` (`property.api`) và `ResidencyLookup` (`residency.api`).
- **BM-022c:** Tích hợp sự kiện tự động sau commit (`AFTER_COMMIT`) với `dedup_key` chống gửi trùng cho sự kiện `VerificationSubmittedEvent`/`VerificationApprovedEvent` từ `identity.api`, và cung cấp `notification.api.NotificationPublisher`. Phase 1 chỉ dùng In-App REST, chưa gửi email.
- Contract & kiểm chứng: [docs/api/notification.md](api/notification.md); `.\mvnw.cmd clean test -Dtest=NotificationTargetValidatorTest,NotificationRecipientResolverTest,NotificationIntegrationTest` trên DB MySQL trống `bluemoon_test_notif_v10` pass **12/12** (`BUILD SUCCESS`).

## 6. Refine và cập nhật

Mỗi item trước khi Ready cần actor/value, acceptance cụ thể (Given/When/Then khi hữu ích), quyết định liên quan, phạm vi API/schema, phụ thuộc và ước lượng của Developers. Owner chỉ ghi khi người thực tế nhận việc. Khi bắt đầu/Review, cập nhật trạng thái trong bảng và thêm liên kết bằng chứng bên dưới item, không tự ghi Done theo kế hoạch.

Nếu chuyển sang issue tracker, giữ ID và liên kết một-một, chọn nơi duy nhất sở hữu trạng thái theo [agile.md](agile.md).
