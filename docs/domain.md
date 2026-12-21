# Phạm vi và luật nghiệp vụ BlueMoon

Bản 0.2, ngày 2026-10-24. Đây là baseline nghiệp vụ để bàn giao; chưa phải physical ERD, DDL hoặc bảng giá đã triển khai. Quy ước trạng thái ở [README](../README.md#4-cách-đọc-quyết-định).

## 1. Quyết định của bản viết mới

| ID | Quyết định | Trạng thái |
|---|---|---|
| C-01 | Repo chứa backend Spring Boot REST API và web frontend tại `frontend/`; frontend chỉ dùng API công khai `/api/v1` | CONFIRMED |
| C-02 | Viết mới từ khung hiện tại, không chuyển code/lịch sử Git cũ | CONFIRMED |
| C-03 | Đợt chuẩn bị tạo tài liệu và khung package; chưa giao triển khai nghiệp vụ | CONFIRMED |
| C-04 | Làm Agile theo sprint; cadence/ngày/nhân sự chốt tại Planning | CONFIRMED |
| C-05 | Rules ngắn, service mapping DTO, controller trả `ResponseEntity<DTO>` | CONFIRMED |
| C-06 | Thay đổi schema/dữ liệu danh mục bắt buộc có SQL migration cùng PR với code | CONFIRMED |

C-03 mô tả phạm vi đợt chuẩn bị, không cấm các nhiệm vụ code được giao sau này. Stack và hiện trạng thực thi chỉ cập nhật tại [README](../README.md#2-hiện-trạng-có-thể-kiểm-tra).

## 2. Nguồn kế thừa và thứ tự ưu tiên

Theo yêu cầu đối chiếu BlueMoon cũ, dùng **vòng chốt mới nhất ngày 2026-10-23**, mục 8 của `docs/02_APPROVED_BUSINESS_RULES.md` (`BR-R04..BR-R14`), cùng các luật cũ còn hiệu lực được mục này giữ lại. Đã đối chiếu thêm `docs/review-v1/IDENTITY.md` và `PAYMENTS.md`.

Nguồn được đọc tại project cũ `D:\SE\BlueMoon`; phần cần dùng đã được tóm tắt dưới đây để repo mới tự đủ ngữ cảnh. Các luật **INHERITED** là baseline kế thừa để refine, không phải phê duyệt số bảng, schema mẫu hoặc kết quả triển khai cũ. Yêu cầu trực tiếp mới hơn của chủ dự án có ưu tiên.

Không dùng `01_SOURCE_SCOPE.md`, `03_ARCHITECTURE_MODULES.md` hoặc đề xuất `27_SIMPLIFIED_V1_DESIGN_PROPOSAL.md` để ghi đè vòng chốt mới hơn: chúng còn mô tả tổ chức, grants hoặc lịch sử diện tích đã được thay thế. Đề xuất bỏ bảng verification/audit chưa phải quyết định chốt schema.

## 3. Product Goal

Ban quản trị quản lý tài sản/cư trú và thực hiện luồng lập phí -> ghi nhận thu -> xem báo cáo qua API có phân quyền, số liệu truy nguyên được.

Các khái niệm phải tách biệt: **Person** (người thật), **UserAccount** (đăng nhập), **Owner** (sở hữu), **Household/head** (hộ/chủ hộ), **Occupancy** (cư trú), **billed person** (người chịu phí trên hóa đơn), **payer** (người thực nộp). Một người có thể giữ nhiều quan hệ; không tạo hồ sơ người trùng theo từng vai trò.

## 4. Luật V1 kế thừa đang dùng để refine

| ID | Luật INHERITED | Nguồn cũ |
|---|---|---|
| L-01 | Một chung cư; tài sản gồm APARTMENT/PENTHOUSE/KIOSK. V1 chỉ chủ cá nhân, chưa có chủ tổ chức | BR-S01, BR-C04, BR-R04 |
| L-02 | Giữ đồng sở hữu và một đại diện chịu phí; không chia phí theo tỷ lệ sở hữu, không bịa tỷ lệ còn thiếu | BR-R04, BR-R10, BR-A02 |
| L-03 | Căn đã bán: chủ sở hữu chịu phí kể cả cho thuê lại. BUILDING_TENANT chỉ khi thuê trực tiếp từ chung cư; không suy ra từ việc thiếu ownership | BR-R05 |
| L-04 | Người chịu phí/giá/diện tích được xác định ngày 01 của kỳ tháng, không prorate chuyển nhượng giữa tháng. Diện tích cố định sau ACTIVE, không làm tính năng sửa/lịch sử diện tích ở V1 | BR-A06, BR-R10, BR-R12 |
| L-05 | Một tài sản cư trú tối đa một hộ chính; một người tối đa một hộ chính cùng thời điểm. Sở hữu và cư trú độc lập; tạm vắng không tự kết thúc tư cách thành viên | BR-C05/C06, INV-07, BR-R02 |
| L-06 | Account tự đăng ký được lưu pending trong DB; ADMIN đối chiếu và liên kết Person rồi cấp USER. Không tự xác minh bằng ID/role client gửi; có account không tự là cư dân/chủ | BR-R08 |
| L-07 | USER chỉ xem invoice có `billed_person_id` trùng Person đã xác minh của account ACTIVE; người nộp thay/chủ hộ/đồng sở hữu không tự có quyền. Chủ cũ giữ quyền xem invoice ghi cho mình; không dùng grants xem phí ở V1 | BR-A08, BR-R06 |
| L-08 | Hóa đơn nháp được sửa. Đã phát hành không sửa số tiền; chỉ hủy và lập bản thay thế khi không có khoản thu hợp lệ, giữ bản cũ. Đã có thu hợp lệ thì chặn sửa/hủy invoice | BR-R09 |
| L-09 | Tiền VND làm tròn nguyên đồng HALF_UP. Thiếu đơn giá/đối tượng/diện tích hợp lệ thì không phát hành; không áp giá nhà ở cho ki-ốt theo suy đoán | BR-A04/A07, BR-R10 |
| L-10 | Ghi thu tiền mặt/chuyển khoản thủ công, cho thu nhiều lần nhưng không vượt nợ. Một payment có nhiều receipts, mỗi receipt chỉ một dòng phí hoặc một đợt đóng góp + một hộ; tổng receipts bằng thực nhận, không cộng payment và receipt hai lần | BR-S05, BR-C09, INV-09, BR-R10 |
| L-11 | VOID sửa nhập nhầm, giữ người/thời điểm/lý do; không hard-delete, không đồng nghĩa hoàn tiền. V1 chưa có refund, prepayment hoặc giảm nợ sau thu | BR-R09/R10 |
| L-12 | Đóng góp theo hộ, tự nguyện; chưa đóng không thành công nợ. Quyền USER xem đóng góp toàn hộ/chủ hộ cần chốt thêm | BR-C08, BR-R10, cuối mục 8 |
| L-13 | Sprint 1 theo hướng access JWT + refresh token; giữ kiểm tra account/credential/quyền theo policy. Dạng refresh, TTL, cookie, rotation/reuse, logout chưa chốt | BR-R13/R14 |
| L-14 | Timestamp thao tác theo UTC, ngày hiệu lực dùng LocalDate, múi giờ nghiệp vụ Asia/Ho_Chi_Minh; không lấy timezone máy làm rule | Mục 6 luật cũ |
| L-15 | Một Person không có account thứ hai khi trở thành nhân viên; thêm quyền vào account đã xác minh. Đổi credential/quyền thực sự phải vô hiệu token cũ và yêu cầu đăng nhập lại; cơ chế cụ thể theo O-02 | BR-A11/A12, BR-R13, Identity review |

Các bất biến cần có test; không coi FK/UNIQUE hoặc một cột `version` là tự giải quyết toàn bộ concurrency. Schema review cũ đề xuất giữ `person.version`, `user_account.version` và version credential; cách áp dụng phải được thiết kế/kiểm chứng, không mặc định có sẵn.

## 5. Role và ranh giới module

Role kế thừa từ BR-R07, **chưa phải ma trận endpoint chi tiết**:

| Role | Phạm vi công việc |
|---|---|
| ADMIN | Account/role và duyệt xác minh; không mặc nhiên có mọi quyền nghiệp vụ |
| MANAGER | Person, tài sản, sở hữu/người chịu phí, cư trú, cấu hình giá; đọc/kiểm tra theo nhiệm vụ |
| ACCOUNTANT | Lập hóa đơn, ghi thu, theo dõi công nợ |
| USER | Dữ liệu cá nhân và invoice thuộc phạm vi L-07; quyền chi tiết theo O-01 |

OWNER/HEAD/RESIDENT là quan hệ nghiệp vụ, không role phân quyền độc lập. Cấp/đổi quyền không thay Person của account tùy tiện.

| Module | Dữ liệu/use case chịu trách nhiệm |
|---|---|
| `identity` | Person chuẩn, account/role, xác minh, token; Person do MANAGER quản lý, ADMIN đối chiếu khi duyệt |
| `property` | Tài sản, sở hữu, đại diện chịu phí/BUILDING_TENANT |
| `residency` | Hộ, thành viên, chủ hộ, nơi ở và biến động |
| `billing` | Loại/policy phí, kỳ, invoice/dòng phí và nghĩa vụ thu |
| `collection` | Payment thực nhận, receipt/phân bổ, VOID |
| `contribution` | Chiến dịch, kiểm tra đối tượng và kết quả đóng góp; ghi tiền do collection điều phối |
| `reporting` | Đọc/tổng hợp/đối chiếu từ nguồn trên, không sửa số nguồn |

Chọn `identity` làm chủ quản Person là BASELINE tổ chức code để tránh nhân bản hồ sơ; không yêu cầu giữ schema 7 bảng của bản cũ. Từ `collection` là tên module; `payment` là sự kiện tiền thực nhận, không thêm một bảng collection thứ hai cho cùng giao dịch.

## 6. Điểm còn phải refine theo chức năng

| ID | Cần quyết định thêm | Trước công việc |
|---|---|---|
| O-01 | Ma trận endpoint/đối tượng chi tiết, giới hạn self/ADMIN; quyền xem hồ sơ hộ/đóng góp | Protected API tương ứng; bốn role nền đã có ở mục 5 |
| O-02 | TTL/key/claim JWT, refresh format/rotation/reuse, lưu/truyền token, logout và tác động khóa account/đổi password/role | BM-002/BM-003/BM-004 |
| O-03 | Phạm vi đăng ký/duyệt trong Sprint 1; gộp metadata duyệt vào account hay bảng riêng | BM-005; không tự bỏ yêu cầu xác minh |
| O-04 | Schema Person tối thiểu, uniqueness/liên kết account, bootstrap người/account hợp lệ | BM-001 và các story hồ sơ người/xác minh |
| O-05 | Unit tạo mới ở trạng thái `DRAFT` (`billableAreaM2` có thể `null`), được sửa toàn bộ trường hoặc xóa thật (`DELETE`) khi còn `DRAFT` (trả `409 UNIT_IN_USE` nếu đã có tham chiếu). Kích hoạt sang `ACTIVE` bắt buộc có `billableAreaM2 > 0`. `unitCode` sau `trim().toUpperCase(Locale.ROOT)` dài `1..40` chỉ gồm `[A-Z0-9_-]`; `floorNumber` trong `[-5..200]`. Mọi `PUT` kiểm tra `version` chống ghi đè (`409 UNIT_VERSION_CONFLICT`). Sau `ACTIVE`: không xóa, không sửa `billableAreaM2` và `unitType`; cho phép `MANAGER` sửa `unitCode` và `floorNumber` khi nhập nhầm (hóa đơn kỳ ở BM-011 lưu snapshot `unitCode`). Quyền: `MANAGER` (`ACTIVE`) tạo/sửa/xóa nháp/kích hoạt; `MANAGER` và `ACCOUNTANT` (`ACTIVE`) xem/tìm căn. `BUILDING_TENANT` bắt buộc có `evidenceRef` và chỉ áp dụng khi căn không có chủ sở hữu trong kỳ. Quy trình bán căn đang có `BUILDING_TENANT`: `MANAGER` đóng kỳ `BUILDING_TENANT` tại ngày `D` (`validTo = D`), sau đó ghi nhận `unit_ownership` (và gán đại diện `OWNER`) từ `validFrom >= D`. | BM-006/BM-007 (CONFIRMED) |
| O-06 | `unit_ownership` và `billing_responsibility` dùng khoảng ngày nửa mở `[validFrom, validTo)` (`validTo = null` là còn hiệu lực); `validFrom`, `validTo` (khi đóng kỳ) và `transferDate` không được ở tương lai so với ngày hiện tại tại `Asia/Ho_Chi_Minh`. Hỗ trợ đồng sở hữu nhiều `Person` trong cùng kỳ, `sharePercentage` có thể `null`, nếu có thì tổng tại mọi mốc biên thay đổi tập sở hữu hiệu lực trong khoảng không vượt `100.00`. Mỗi căn tại một ngày có tối đa 01 `billing_responsibility` hiệu lực (`OWNER` phải tham chiếu `ownership_id` của đúng chủ và nằm trong khoảng hiệu lực sở hữu; `BUILDING_TENANT` không có `ownership_id`, phải có `evidenceRef` và không giao với bất kỳ `unit_ownership` nào); hỗ trợ API đóng kỳ ngoài luồng chuyển nhượng (lưu `closed_by_account_id`, `closed_at`). Chuyển nhượng tại `transferDate` yêu cầu mọi `unit_ownership` và mọi `billing_responsibility` trên căn có `validFrom < transferDate`, đóng các bản ghi đang hiệu lực tại `transferDate` (`saveAndFlush` trước khi thêm bản mới) và mở bản ghi sở hữu mới từ `transferDate`, giữ nguyên lịch sử; nếu không truyền `billingResponsiblePersonId`, kỳ chịu phí cũ vẫn bị đóng tại `transferDate` và từ `transferDate` căn tạm chưa có người chịu phí. Hồi tố: trước BM-011 cho phép ghi/chuyển nhượng lùi ngày miễn không đè `validFrom` kỳ đã có; khi có BM-011 hóa đơn giữ snapshot `billed_person_id` không tự tính lại (L-08). Lập phí kỳ `YYYY-MM` lấy snapshot tại ngày `01` của kỳ (L-04, không prorate giữa tháng). | BM-007/BM-011 (CONFIRMED cho BM-007) |
| O-07 | BM-008 và BM-009 đã chốt quyền (`MANAGER` ghi, `MANAGER`/`ACCOUNTANT` xem), `relationshipToHead` tùy chọn cho `MEMBER`, tìm/liệt kê hộ (`GET /api/v1/households`), rời MEMBER, đổi HEAD, đóng hộ, giới hạn căn/hộ và hủy lịch tương lai; danh sách trường bổ sung của Person (bí danh, nơi sinh, nguyên quán, dân tộc, nghề nghiệp, nơi làm việc, ngày/nơi cấp CCCD) thuộc bảng `person` (`identity`), còn biến động nhân khẩu mở rộng (`MOVE_IN` kèm nơi ở trước, `MOVE_OUT`, `TEMP_ABSENCE`, `TEMP_RESIDENCE`) thực hiện ở bước tiếp theo của `residency`. | BM-008/BM-009 (CONFIRMED cho phần đã triển khai) |
| O-08 | **BM-010/BM-011 (CONFIRMED cho phần policy BM-010):** Hỗ trợ đủ 4 `calculation_method` (`AREA_RATE`, `QUANTITY_RATE`, `FIXED`, `EXTERNAL_AMOUNT`); `generate-monthly` tự tính cho các phí bắt buộc `AREA_RATE` và `FIXED`, thành tiền VND làm tròn nguyên đồng `HALF_UP` (L-09). Cấu hình loại phí và đơn giá thuộc `MANAGER` (`ACTIVE`); xem thuộc `MANAGER` và `ACCOUNTANT` (`ACTIVE`). Khoảng hiệu lực `fee_rate` dùng `[validFrom, validTo)`, cho phép `validFrom` ở quá khứ, hôm nay hoặc tương lai để cấu hình trước bảng giá; đóng kỳ yêu cầu `validTo > validFrom`; cấm đổi `calculation_method` khi đã có `fee_rate` hoặc `invoice_line` tham chiếu. *(Phần batch/số hóa đơn/paid_amount của BM-011 hoàn thiện cùng review nhánh `billing`.)* | BM-010/BM-011; VND/HALF_UP theo L-09 |
| O-09 | **BM-013/BM-014/BM-016:** Số chứng từ dùng `PAY-YYYYMMDD-XXXXXXXX` / `RCP-YYYYMMDD-XXXXXXXX` (8 hex ngẫu nhiên). Chống ghi trùng bằng header `Idempotency-Key` + SHA-256 `request_hash` (`(recorded_by_account_id, idempotency_key)`): cùng payload trả `200 OK`, khác payload trả `409 IDEMPOTENCY_KEY_CONFLICT`. `BANK_TRANSFER` bắt buộc `bankReference`; `CASH` không dùng `bankReference`. Cho phép `payerPersonId` hoặc `payerName` vãng lai; 1 `payment` có thể trộn `receipt` `FEE` và `CONTRIBUTION` (tổng bằng `totalAmount`, không thu vượt nợ). `receivedAt` (mặc định `now`) không vượt quá hiện tại, quy đổi `receivedOn` theo `Asia/Ho_Chi_Minh`. Chỉ `ACCOUNTANT` (`ACTIVE`) ghi thu và `VOID`; `ACCOUNTANT` và `MANAGER` (`ACTIVE`) xem. **BM-016 (CONFIRMED)** cho phép đóng hộ lùi ngày, giữ nguyên biên nhận thuộc khoản thu `POSTED` và từ chối khoản thu mới có `receivedOn >= closedOn`. Chỉ dùng `VOID` khi xác định chứng từ nhập sai. | BM-013/BM-014/BM-016; không thêm refund/thu vượt |
| O-10 | Metadata truy vết tối thiểu, lưu trữ và có/không có bảng audit chung | Story liên quan; VOID luôn giữ người/thời điểm/lý do |
| O-11 | JSON date/time/amount, pagination và mã lỗi trong contract API | Trước API tương ứng; UTC/zone theo L-14 |
| O-12 | Vai trò nhóm, capacity, ngày bắt đầu/cadence và deadline | Sprint Planning; không tự điền lịch/ước lượng |
| O-13 | **BM-022 Notification (CONFIRMED, 2026-12-01):** Phase 1 triển khai In-App REST (chưa gửi email, SSE để phase sau). Chỉ tài khoản `ACTIVE` mới được gọi `/api/v1/notifications/my/**`; tài khoản `PENDING_VERIFICATION` tiếp tục dùng `/api/v1/verification-requests/my`. Quyền tạo/sửa/xóa `DRAFT` và phát hành thông báo mở cho tài khoản `ACTIVE` có role `ADMIN`, `MANAGER` hoặc `ACCOUNTANT`. Hỗ trợ lọc đối tượng gửi theo tầng (`BY_FLOOR`), căn (`BY_UNIT`), hộ (`BY_HOUSEHOLD`), role (`BY_ROLE`), tài khoản cụ thể (`SPECIFIC_ACCOUNTS`) và toàn bộ tài khoản `ACTIVE` (`ALL_ACTIVE_ACCOUNTS`). Thông báo liên quan hóa đơn tuân thủ phạm vi `L-07`. | BM-022 (CONFIRMED) |

**BM-008 (CONFIRMED, 2026-11-11):** Khi tạo hộ với chủ hộ ban đầu, `validFrom` được phép là ngày quá khứ hoặc tương lai. Hệ thống lưu đúng ngày hiệu lực được gửi; quan hệ chủ hộ chỉ có hiệu lực từ ngày đó. Chủ hộ là một membership `HEAD`; khoảng hiệu lực là `[validFrom, validTo)`, `validTo = null` nghĩa là chưa kết thúc. Mỗi hộ tối đa một chủ hộ đang mở và mỗi Person tối đa một quan hệ hộ chính đang mở.

**BM-008b (CONFIRMED, 2026-11-14; bổ sung quyền cư dân 2026-12-19):** Xem/tìm hộ, xem thành viên và lịch sử biến động quản trị dành cho account `ACTIVE` có role `MANAGER` hoặc `ACCOUNTANT`; thêm thành viên chỉ dành cho account `ACTIVE` có role `MANAGER`, hỗ trợ `relationshipToHead` tùy chọn (tối đa 100 ký tự). Ngày bắt đầu membership `MEMBER` có thể ở quá khứ hoặc tương lai, lưu đúng ngày được gửi, nhưng không được trước ngày bắt đầu của chủ hộ đầu tiên; bằng ngày chủ hộ được phép. Tài khoản `ACTIVE` có role `USER` được xem thông tin hộ hiện tại của chính mình qua `GET /api/v1/households/my` (mọi thành viên hiện tại gồm `HEAD` và `MEMBER` của hộ `ACTIVE` hiệu lực hôm nay theo `Asia/Ho_Chi_Minh` đều xem được thông tin hộ, danh sách thành viên hiện tại và căn đang cư trú; nếu hộ đã `CLOSED` hoặc chưa thuộc hộ nào thì trả trạng thái chưa thuộc hộ). `ADMIN` giữ nguyên không có quyền nghiệp vụ ở `residency`.

**BM-008c (CONFIRMED, 2026-11-12):** BM-008 gồm rời MEMBER, đổi HEAD và đóng hộ; gắn hộ với căn thuộc BM-009. Ngày rời MEMBER (`validTo`, ngày đầu không còn là thành viên) có thể ở quá khứ hoặc tương lai, nhưng phải sau `validFrom`. Đổi HEAD chỉ chọn một MEMBER đang mở của cùng hộ; HEAD cũ ở lại với vai trò MEMBER và các khoảng vai trò cũ được giữ. `transferDate` có thể ở quá khứ hoặc tương lai, phải sau ngày bắt đầu của cả hai membership để không tạo khoảng rỗng. Đóng hộ tại `closedOn` là hôm nay hoặc quá khứ theo `Asia/Ho_Chi_Minh`, kết thúc mọi membership còn mở trong một transaction và đặt trạng thái `CLOSED` ngay; không mở lại hộ trong BM-008. Nếu ngày đóng cắt qua một khoảng lịch sử hoặc đứng trước/bằng ngày bắt đầu một membership, thao tác bị chặn để tránh ghi đè lịch sử. Quyền các thao tác ghi này là account `ACTIVE` có role `MANAGER`.

**BM-008d (CONFIRMED, 2026-11-12):** Có thể hủy lịch rời MEMBER hoặc đổi HEAD trước ngày hiệu lực; ghi lại người/thời điểm đặt và hủy. Không tự sửa ngày hiệu lực hoặc hủy sau khi biến động đã có hiệu lực. Hủy một lần đổi HEAD chỉ khi đó là lần đổi cuối cùng còn lịch và các biến động dựa trên vai trò mới đã được hủy trước. Hủy lịch rời không được tạo khoảng membership Person chồng lấn với hộ khác. Các vai trò mới chưa từng có hiệu lực được gỡ khi hủy; sự kiện đặt/hủy vẫn được lưu để tra cứu. Khi lịch tương lai gây xung đột với ngày đóng hộ, người quản lý hủy lịch trước rồi đóng hộ.

**BM-009 (CONFIRMED, 2026-11-14):** Mỗi hộ tối đa một căn ở chính và mỗi căn tối đa một hộ chính tại cùng một ngày. Chỉ gắn hộ với căn `APARTMENT` hoặc `PENTHOUSE` đang `ACTIVE`; không gắn `KIOSK`. Quyền ghi cư trú thuộc `MANAGER` (`ACTIVE`); quyền xem lịch sử cư trú và lịch sử biến động thuộc `MANAGER` và `ACCOUNTANT` (`ACTIVE`). Ngày bắt đầu, chuyển và rời căn được phép ở quá khứ hoặc tương lai nếu các khoảng cư trú không chồng lấn. Khoảng hiệu lực dùng `[validFrom, validTo)`, trong đó `validTo` là ngày đầu tiên không còn cư trú ở căn. Trước khi đóng hộ phải kết thúc quan hệ cư trú; đóng hộ không tự sửa lịch sử cư trú. Sở hữu và cư trú độc lập; tạm trú/tạm vắng chưa thuộc phạm vi đã chốt của BM-009.

**BM-009b (CONFIRMED, 2026-11-12):** Cho hủy lịch nhận/chuyển/rời căn trước ngày hiệu lực khi nhập nhầm. Giữ dấu vết người và thời điểm đặt/hủy lịch; không sửa trực tiếp ngày hiệu lực hoặc xóa dấu vết sự kiện. Chỉ hủy lịch còn là bước cuối cùng của chuỗi biến động; nếu có thay đổi phụ thuộc thì phải hủy các bước sau trước.

**BM-015 (CONFIRMED, 2026-11-30):** Đợt đóng góp tự nguyện (`contribution_campaign`) theo vòng đời một chiều `DRAFT → OPEN → CLOSED`, mã đợt (`campaignCode`, tự `trim()` hai đầu trước khi kiểm tra `@NotBlank` và giới hạn tối đa 40 ký tự) duy nhất không phân biệt hoa thường; khoảng hiệu lực nửa mở **`[startsOn, endsOn)`** theo ngày dương lịch (`LocalDate`, `endsOn` tùy chọn và nếu có phải `> startsOn`). Chỉ được sửa thông tin (có kiểm tra `version` chống ghi đè) khi còn `DRAFT`. `MANAGER` (`ACTIVE`) được mở đợt **trước, đúng hoặc sau ngày `startsOn`** (bao gồm mở muộn) miễn chưa hết hạn tại hôm nay theo `Asia/Ho_Chi_Minh` (`endsOn == null || endsOn > today`), và được đóng thủ công bất kỳ lúc nào khi đang `OPEN`; không mở lại sau `CLOSED`. Khi ghi thu ở BM-016, `startsOn` và `endsOn` vẫn là biên kiểm tra ngày thực nhận `receivedOn`. Quyền HTTP hiện tại: `MANAGER` (`ACTIVE`) ghi (`POST`/`PUT`), `MANAGER` và `ACCOUNTANT` (`ACTIVE`) đọc mọi trạng thái (`DRAFT`/`OPEN`/`CLOSED`), `USER` (`ACTIVE`) đọc các đợt `OPEN` và `CLOSED` (ẩn hoàn toàn `DRAFT`, hỏi trực tiếp ID đợt `DRAFT` trả `404`), `ADMIN` giữ nguyên không có quyền ở `contribution`.

**BM-016 (CONFIRMED):** Đóng góp là tự nguyện, hộ chưa đóng không phát sinh công nợ (L-12). Điều kiện hợp lệ của đợt khi ghi thu yêu cầu trạng thái `OPEN` và ngày thực nhận tiền (`receivedOn` theo `Asia/Ho_Chi_Minh`) nằm trong `[startsOn, endsOn)`. Điều kiện hợp lệ của hộ tại `receivedOn` được tra cứu qua `residency.api.HouseholdLookup`: kiểm tra hiệu lực hộ theo khoảng nửa mở **`[startedOn, closedOn)`** (`startedOn` là `MIN(validFrom)` của các membership vai trò `HEAD`, giữ nguyên qua `HEAD_TRANSFER`; `closedOn` là `household.closedOn` hoặc `null` nếu đang `ACTIVE`), **không** bắt buộc hộ đang có bản ghi cư trú ở một căn (`household_occupancy`) tại `receivedOn`, và cho phép ghi nhận lùi ngày trước `closedOn` kể cả khi hộ hiện đã `CLOSED`. Khi kiểm tra cho Collection (`ContributionTargetValidator.validateForCollection`), cả `validateForCollection` và `HouseholdLookup.findEligibilityOnForShare` dùng `Propagation.MANDATORY` (bắt buộc tham gia transaction ghi `payment`/`receipt` của bên gọi) và giữ khóa chia sẻ `FOR SHARE` trên `contribution_campaign` rồi `household` tới khi transaction kết thúc để tuần tự hóa với đóng đợt/đóng hộ (`FOR UPDATE`): ghi thu giữ khóa trước thì đóng hộ phải chờ; đóng hộ giữ khóa trước thì validator chờ và đọc `closedOn` mới nhất. Phần ghi tiền (`payment`/`receipt`), chống ghi trùng và `VOID` thuộc module `collection` qua hợp đồng `contribution.api.ContributionTargetValidator`. Cho phép đóng hộ lùi ngày theo quy tắc `residency` kể cả khi đã ghi thu tại hoặc sau ngày dự kiến đóng. Biên nhận của khoản thu `POSTED` được giữ để đối chiếu lịch sử. Khoản thu mới tại `receivedOn >= closedOn` bị từ chối. Chỉ thực hiện `VOID` trong `collection` khi xác định chứng từ nhập sai.

Chốt và cập nhật đáp án tại đây/ADR khi giao story; chỉ dừng phần phụ thuộc trực tiếp. Chưa có đơn giá thật, danh sách căn/người hoặc schema cuối cùng; không tự tạo dữ liệu production.

Để đối soát QR đã phát hành khi đợt còn mở, kế toán có thể ghi nhận sau khi đợt đóng nếu thời điểm thực nhận chậm nhất tại lúc đóng và ngày thực nhận vẫn thuộc kỳ hiệu lực của đợt và hộ.

Khi duyệt QR, kế toán đối chiếu mã giao dịch từ sao kê. Với QR đã hết hạn mà cư dân chưa báo chuyển, kế toán phải nhập thời điểm thực nhận từ sao kê và chỉ duyệt nếu tiền về trước hoặc đúng hạn QR. Yêu cầu đã báo chuyển tiếp tục chờ đối soát sau hạn QR.

### BM-024 — Thẻ và phí gửi xe

**Đã chốt.** Thẻ xe máy hoặc ô tô gắn với hộ. Phí gửi xe lên hóa đơn của căn mà hộ cư trú chính vào ngày 01 của tháng.

#### Đăng ký và cấp thẻ

- Cư dân là thành viên hiện tại của hộ đang hoạt động và có cư trú chính tại căn hộ hoặc penthouse có thể gửi đơn bất cứ ngày nào. Chỉ người đứng đơn còn thuộc hộ mới được rút đơn đang chờ.
- Quản lý duyệt, từ chối hoặc cấp thẻ tại quầy. Khi cấp thẻ, quản lý chọn ngày bắt đầu là ngày 01 sớm nhất chưa qua và thuộc kỳ mà hóa đơn căn chưa phát hành. Ví dụ, nếu duyệt ngày 02/06 thì kỳ sớm nhất có thể chọn là 01/07. Quản lý cần nhập ngày này vì khi để trống, BlueMoon dùng ngày hôm nay.
- Kế toán lập hóa đơn sau khi chốt danh sách thẻ của kỳ. Nếu đã lập nháp, kế toán đối chiếu số xe và cập nhật trước khi phát hành. BlueMoon thông báo trong ứng dụng khi có đơn mới và khi quản lý xử lý đơn của cư dân.

#### Tạm khóa và kết thúc hiệu lực

| | Tạm khóa | Kết thúc hiệu lực |
|---|---|---|
| Khi nào dùng? | Xe vẫn đăng ký gửi nhưng còn phí gửi xe quá hạn. Quản lý thao tác trên thẻ đã bắt đầu hiệu lực. | Xe ngừng gửi. Quản lý nhập ngày ngừng thực tế, kể cả khi thẻ đang tạm khóa. |
| Có dùng thẻ để vào bãi được không? | Dừng quyền sử dụng trong thời gian khóa. | Hết quyền sử dụng kể từ ngày kết thúc. |
| Biển số và số thẻ | Giữ cho chính thẻ đang tạm khóa. | Có thể dùng lại cho kỳ mới kể từ ngày kết thúc, nếu không trùng với thẻ khác. |
| Muốn gửi tiếp | Kế toán mở lại chính thẻ cũ sau khi ghi thu và BlueMoon xác nhận đã hết nợ phí gửi xe quá hạn liên quan. Hộ phải còn đủ điều kiện cư trú. | Quản lý cấp một kỳ hiệu lực mới. Thẻ cũ được giữ để đối soát. |

Phí được coi là quá hạn từ ngày sau hạn thanh toán. BlueMoon xét phần còn nợ của đúng loại xe trên hóa đơn đã phát hành, ở các kỳ mà thẻ có hiệu lực và hộ cư trú chính tại căn ghi trên hóa đơn vào ngày 01. Trả một phần chưa đủ điều kiện mở lại. Mỗi lần tạm khóa hoặc mở lại đều lưu người thao tác, thời điểm và lý do.

**Kiểm tra tại cổng.** Trong thời gian tạm khóa, thẻ không được chấp nhận để vào bãi. BlueMoon hiện ghi nhận và hiển thị trạng thái thẻ. Nếu kiểm tra thủ công, bảo vệ đối chiếu trạng thái với ban quản lý trước khi cho xe vào. Cách bảo vệ tra cứu trực tiếp và cơ chế barie tự chặn là phần vận hành, tích hợp chưa được triển khai trong BM-024.

#### Tính phí theo tháng

- Kế toán tính phí theo **số thẻ còn trong kỳ hiệu lực vào ngày 01 × đơn giá của từng loại xe**. Ngày bắt đầu được tính, ngày kết thúc không được tính. Thẻ tạm khóa vẫn nằm trong danh sách tính phí khi hộ còn đăng ký và đủ điều kiện cư trú.
- Phí tính trọn tháng theo L-04. Ví dụ, thẻ đã có hiệu lực ngày 01/06 thì tính đủ tháng 6. Nếu tạm khóa từ 15/06 và hộ vẫn còn đăng ký vào 01/07, tháng 7 vẫn tính phí. Nếu kết thúc hiệu lực từ 15/06, tháng 7 không tính phí cho thẻ đó.
- Loại xe có số lượng bằng 0 thì không tạo dòng phí. Có xe nhưng thiếu đơn giá hiệu lực thì bỏ qua căn khi lập hóa đơn hàng loạt và báo lý do. Mức 70.000 đ/xe máy và 1.200.000 đ/ô tô mỗi tháng là giá mẫu tại căn hộ và penthouse. Đơn giá lấy từ bảng giá đang có hiệu lực theo L-09. Người chịu phí, quyền xem và quy tắc chỉnh hóa đơn theo L-03, L-07 và L-08.

#### Dùng lại biển số, số thẻ và xử lý khi rời căn

- BlueMoon so biển số sau khi bỏ dấu gạch ngang, dấu chấm và khoảng trắng, rồi chuyển thành chữ hoa. Một biển số chỉ có một đơn chờ hoặc một thẻ còn mở, kể cả thẻ đã lên lịch hoặc đang tạm khóa. Hai thẻ dùng cùng biển số hoặc cùng số thẻ vật lý không được chồng lấn ngày hiệu lực.
- Khi rời căn hoặc hủy lịch nhận căn, xử lý thẻ nếu thao tác làm hộ mất cư trú cần thiết cho thẻ. Trước khi đóng hộ, xử lý hết đơn chờ và kết thúc các kỳ hiệu lực thẻ chậm nhất vào ngày đóng hộ, kể cả thẻ tạm khóa.

## 7. Ngoài V1

JavaFX/Android trong repo này; chủ sở hữu tổ chức; hợp đồng thuê; grants xem phí; payment gateway/đối soát tự động; refund/prepayment/chi tiền; sửa/lịch sử diện tích sau ACTIVE; multi-tenant/microservices. Điện/nước/internet và notification mở rộng để backlog V2 khi được yêu cầu.
