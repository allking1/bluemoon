# DESIGN.md — Giao diện BlueMoon

Bản 0.1, ngày 2026-11-26. Hướng thiết kế đã chốt: **C3 · Ban ngày**.
Mockup tham chiếu: [canvas thiết kế](https://claude.ai/artifact/6rxMujtEfAANrkjschvzLK#artboard-C3-BanNgay) (riêng tư cho tới khi chủ canvas chia sẻ).

Cách đọc trạng thái giống bộ tài liệu backend:

- **CONFIRMED**: người phụ trách giao diện đã chốt.
- **PROPOSED**: đề xuất, dùng tạm cho tới khi được chốt hoặc sửa.

## 1. Nguồn gốc và lý do chọn

| Bước | Nội dung |
|---|---|
| Khởi đầu | So 4 hướng trên cùng màn hình "Danh sách căn hộ": A (Carbon), B (Atlassian), C (GOV.UK), D (Polaris). |
| Giữ của C | Bố cục kiểu GOV.UK: nhãn đặt trên ô nhập, chữ lớn dễ đọc, mã căn in đậm làm tiêu đề dòng, focus luôn nhìn thấy, sidebar nhóm theo nghiệp vụ. Đây là phần "lạ" so với template admin thông thường. |
| Bỏ của C | Header đen tuyền, ba màu bão hòa không liên quan nhau, viền đen 2px, bo góc 0, màu vàng dùng để trang trí. Lý do: lạnh và khó gần. |
| C3 | Một màu chính xanh BlueMoon trên nền giấy ấm, khung (header, sidebar) sáng, bo góc mềm, bóng rất nhẹ. **CONFIRMED** 2026-11-26. |

Bảng màu là màu riêng của BlueMoon, không sao chép token của GOV.UK hay hệ nào khác. Chỉ cấu trúc bố cục là học từ GOV.UK Design System.

## 2. Nguyên tắc

1. **Màu phải mang nghĩa.** Không màu nào dùng chỉ để trang trí.
2. **Một màu chính, vàng/đỏ chỉ để báo.** Xem mục 3.2. **CONFIRMED**
3. **Đọc được khi chiếu máy chiếu.** Chữ thân tối thiểu 15px, tương phản đạt WCAG AA.
4. **Ngày hiệu lực là thông tin hạng nhất.** Mọi quan hệ sở hữu, chịu phí, thành viên hộ, cư trú đều có khoảng `[validFrom, validTo)` và phải hiển thị rõ (mục 6).
5. **Đa ngôn ngữ từ ngày đầu, tiếng Việt là mặc định.** Mọi chữ hiển thị đi qua khóa dịch, không viết cứng trong component. Mã enum (`ACTIVE`, `DRAFT`…) chỉ tồn tại trong code, không hiển thị ra màn hình (mục 5, mục 12). **CONFIRMED**

## 3. Màu

### 3.1. Token

Đặt tên theo vai trò, không theo màu. Dùng dưới dạng CSS custom property.

| Token | Giá trị | Dùng cho |
|---|---|---|
| `--bm-bg` | `#FAF8F4` | Nền trang (giấy ấm) |
| `--bm-surface` | `#FFFFFF` | Thẻ, bảng, header, ô nhập |
| `--bm-surface-subtle` | `#FBFAF7` | Hàng tiêu đề bảng |
| `--bm-border` | `#EBE6DD` | Viền thẻ |
| `--bm-border-strong` | `#E6E1D8` | Viền dưới header |
| `--bm-divider` | `#F3F0EA` | Kẻ giữa các dòng bảng |
| `--bm-divider-section` | `#F0ECE4` | Kẻ giữa các phần trong thẻ |
| `--bm-text` | `#1F2433` | Chữ thân |
| `--bm-heading` | `#1B2A4A` | Tiêu đề, mã căn, ô logo |
| `--bm-text-muted` | `#5C6270` | Chữ phụ, chú thích, tiêu đề cột |
| `--bm-text-label` | `#6B6457` | Nhãn nhóm in hoa trong sidebar và thẻ |
| `--bm-primary` | `#2F55B4` | Nút chính, liên kết, focus |
| `--bm-primary-hover` | `#24448F` | Hover của màu chính; chữ trên nền `--bm-primary-tint` |
| `--bm-primary-tint` | `#E6ECF8` | Mục menu đang chọn, nút phụ, chip vai trò, trạng thái "chờ" |
| `--bm-input-border` | `#8E8A80` | Viền ô nhập (3,4:1 so với nền trắng) |
| `--bm-nav-hover` | `#F0ECE4` | Hover mục menu |

Màu trạng thái, chỉ dùng đúng vai trò ở mục 3.2:

| Token | Chữ / nền | Vai trò |
|---|---|---|
| `--bm-success-fg` / `--bm-success-bg` | `#1D6B3C` / `#E3F1E7` | Trạng thái bình thường, đang hiệu lực |
| `--bm-neutral-fg` / `--bm-neutral-bg` | `#5B5547` / `#F1EDE5` | Nháp, đã đóng, đã hủy, dữ liệu phụ |
| `--bm-warning-fg` / `--bm-warning-bg` | `#7A5200` / `#FDF3DC` | Cảnh báo (**PROPOSED**, chưa có trên mockup) |
| `--bm-danger-fg` / `--bm-danger-bg` | `#B42318` / `#FEF0EE` | Không hợp lệ, lỗi, thao tác phá hủy (**PROPOSED**, chưa có trên mockup) |

Mọi cặp chữ/nền ở trên đạt tối thiểu 4,5:1. Khi thêm màu mới, phải kiểm tra lại tương phản trước khi dùng.

### 3.2. Vai trò màu — **CONFIRMED**

| Vai trò | Màu | Chỉ xuất hiện khi |
|---|---|---|
| Hành động, điều hướng, focus | `--bm-primary` | Luôn có |
| Bình thường / đang hiệu lực | success | Badge trạng thái |
| Trung tính | neutral | Nháp, đã đóng, đã hủy |
| **Cảnh báo** | warning (vàng/hổ phách) | Có điều cần chú ý nhưng không chặn thao tác. Ví dụ: căn `ACTIVE` chưa có người chịu phí, nên sau này sẽ không phát hành được hóa đơn (L-09). |
| **Không hợp lệ / lỗi** | danger (đỏ) | Lỗi validation, xung đột `409`, nút xác nhận thao tác phá hủy (xóa căn nháp, đóng hộ, hủy lịch) |

Quy tắc cứng:

- **Vàng và đỏ không bao giờ là một phần của tông màu chung.** Không dùng cho logo, focus, badge đếm, đường kẻ hay trang trí.
- Badge đếm số việc (ví dụ "4" đơn xác minh chờ duyệt) dùng màu chính. Đó là số việc cần làm, không phải cảnh báo.
- Màu không bao giờ là dấu hiệu duy nhất. Badge trạng thái có chấm (đặc = hiệu lực, rỗng = nháp/đóng); cảnh báo và lỗi luôn kèm icon và chữ.

## 4. Chữ, khoảng cách, hình khối

### 4.1. Chữ

Font **Be Vietnam Pro** (Google Fonts), các độ đậm 400/500/600/700. Font này được thiết kế cho tiếng Việt nên dấu chồng (ậ, ổ, ữ) không bị dính dòng.

| Vai trò | Cỡ / độ đậm | Ghi chú |
|---|---|---|
| Tiêu đề trang (h1) | 32px / 700, line-height 1.15, letter-spacing −0.4px | Màu `--bm-heading` |
| Tên ứng dụng trên header | 19px / 700 | |
| Chữ thân, ô bảng, ô nhập | 15px / 400 | Không nhỏ hơn 15px |
| Nhãn ô nhập | 14px / 600 | Luôn nằm **trên** ô nhập |
| Chú thích, breadcrumb, caption bảng | 14px / 400 | `--bm-text-muted` |
| Tiêu đề cột bảng | 13px / 700 | `--bm-text-muted` |
| Nhãn nhóm | 13px / 700, in hoa, letter-spacing 0.6px | `--bm-text-label` |
| Badge | 13px / 600 | Badge đếm: 12px / 700 |

Bản dịch có thể dài hơn bản tiếng Việt 30–40%. Vì vậy nút, badge và tiêu đề cột không đặt chiều rộng cố định; chữ được xuống dòng thay vì bị cắt.

Mọi cột số (tầng, diện tích, tiền, phiên bản) dùng `font-variant-numeric: tabular-nums` và căn phải, trừ cột tầng và phiên bản đặt cạnh mã.

### 4.2. Khoảng cách và kích thước

- Thang khoảng cách bội số 2px. Hay dùng: 6, 10, 12, 14, 16, 20, 22, 28, 32.
- Đệm trang: 28px trên, 32px ngang. Đệm thẻ: 16–20px.
- Ô nhập và select cao **44px**; nút cao tối thiểu **46px**; mục menu cao tối thiểu **44px**. Mọi vùng bấm ≥ 44 × 44px.
- Sidebar rộng 248px; vùng nội dung tối đa 1100px.

### 4.3. Bo góc và bóng

| Thành phần | Bo góc |
|---|---|
| Ô nhập, select, mục menu | 8px |
| Nút, ô logo | 10px |
| Thẻ (card) | 14px |
| Badge, chip vai trò | tròn hẳn (999px) |

Bóng duy nhất, chỉ dùng cho thẻ: `0 1px 2px rgba(31,36,51,.05), 0 4px 12px rgba(31,36,51,.04)`. Không dùng bóng cho nút.

### 4.4. Focus — **CONFIRMED** (hệ quả của mục 3.2)

`outline: 2px solid var(--bm-primary); outline-offset: 2px`. Riêng mục menu nằm sát nhau thì dùng `outline-offset: -3px` để vòng focus không đè lên mục bên cạnh. Không bao giờ dùng `outline: none` mà không có focus thay thế.

## 5. Nhãn enum (bản `vi`) — **PROPOSED**

Mỗi nhãn là một khóa dịch dạng `enum.<TênEnum>.<GIÁ_TRỊ>`, ví dụ `enum.UnitStatus.DRAFT` → "Nháp". Bảng dưới đây là bản `vi`, cũng là bản gốc để dịch sang ngôn ngữ khác.

| Enum | Giá trị → nhãn | Kiểu hiển thị |
|---|---|---|
| `UnitStatus` | `DRAFT` → Nháp · `ACTIVE` → Hoạt động | neutral (chấm rỗng) · success (chấm đặc) |
| `UnitType` | `APARTMENT` → Căn hộ · `PENTHOUSE` → Penthouse · `KIOSK` → Ki-ốt | chữ thường |
| `HouseholdStatus` | `ACTIVE` → Đang hoạt động · `CLOSED` → Đã đóng | success · neutral |
| `MemberRole` | `HEAD` → Chủ hộ · `MEMBER` → Thành viên | chữ thường |
| `ResponsibilityType` | `OWNER` → Chủ sở hữu · `BUILDING_TENANT` → Thuê trực tiếp từ chung cư | chữ thường |
| `AccountStatus` | `PENDING_VERIFICATION` → Chờ xác minh · `ACTIVE` → Hoạt động · `DISABLED` → Đã vô hiệu hóa | primary-tint · success · neutral |
| `VerificationStatus` | `PENDING` → Chờ duyệt · `APPROVED` → Đã duyệt · `REJECTED` → Bị từ chối | primary-tint · success · neutral (xem ghi chú) |
| `RoleCode` | `ADMIN` → Quản trị hệ thống · `MANAGER` → Ban quản lý · `ACCOUNTANT` → Kế toán · `USER` → Cư dân | chip primary-tint |
| `Gender` | `MALE` → Nam · `FEMALE` → Nữ · `OTHER` → Khác · `UNSPECIFIED` → Không xác định | chữ thường |
| `HouseholdChangeType` | `LEAVE` → Rời hộ · `HEAD_TRANSFER` → Đổi chủ hộ | chữ thường |
| `OccupancyChangeType` | `MOVE_IN` → Nhận căn · `TRANSFER` → Chuyển căn · `LEAVE` → Rời căn | chữ thường |
| `CalculationMethod` | `AREA_RATE` → Theo diện tích · `QUANTITY_RATE` → Theo số lượng · `FIXED` → Cố định mỗi căn · `EXTERNAL_AMOUNT` → Nhập số tiền | chữ thường |
| `InvoiceStatus` | `DRAFT` → Nháp · `ISSUED` → Đã phát hành · `CANCELLED` → Đã hủy | neutral · success · neutral |
| `InvoicePaymentStatus` | `UNPAID` → Chưa thu · `PARTIALLY_PAID` → Thu một phần · `PAID` → Đã thu đủ | primary-tint (chấm rỗng) · primary-tint (chấm đặc) · success; chỉ hiện khi hóa đơn đã phát hành |
| `PaymentMethod` | `CASH` → Tiền mặt · `BANK_TRANSFER` → Chuyển khoản | chữ thường |
| `PaymentStatus` | `POSTED` → Đã ghi nhận · `VOIDED` → Đã hủy (VOID) | success · neutral |
| `ReceiptPurposeType` | `FEE` → Phí · `CONTRIBUTION` → Đóng góp | chữ thường |
| `CampaignStatus` | `DRAFT` → Nháp · `OPEN` → Đang mở · `CLOSED` → Đã đóng | neutral · success · neutral |
| `NotificationStatus` | `DRAFT` → Nháp · `PUBLISHED` → Đã phát hành | neutral · success |
| `NotificationPriority` | `NORMAL` → Thường · `IMPORTANT` → Quan trọng · `URGENT` → Khẩn | không badge · primary-tint (chấm rỗng) · primary-tint (chấm đặc) |
| `NotificationCategory`, `NotificationTargetType`, `UnitAudience` | xem `src/i18n/locales/vi.ts` | chữ thường |

Ghi chú:

- `REJECTED` trong danh sách quản trị là badge neutral, vì đó là kết quả đã xong chứ không phải lỗi. Khi chính cư dân xem đơn bị từ chối của mình, hiển thị một thông báo kiểu danger kèm lý do. Đây là lúc cần báo cho người dùng, đúng mục 3.2.
- Thay đổi đã lên lịch (ngày hiệu lực sau hôm nay) có badge "Đã lên lịch" (primary-tint). Thay đổi đã hủy có badge "Đã hủy" (neutral).
- Mã căn (`unitCode`), mã hộ và số CCCD hiển thị nguyên văn, không dịch.
- Hóa đơn còn nợ, thu một phần, hay thông báo mức "Khẩn" đều là việc cần làm hoặc nội dung, không phải lỗi của hệ thống: dùng màu chính, không dùng vàng/đỏ (mục 3.2).
- Số hóa đơn, số chứng từ, mã phí, mã đợt hiển thị nguyên văn, không dịch.

## 6. Ngày, giờ, số, tiền

Mọi định dạng dùng `Intl` theo locale đang chọn (mục 12); ví dụ dưới đây là `vi-VN`. Tuy vậy **múi giờ nghiệp vụ luôn là `Asia/Ho_Chi_Minh` và tiền luôn là VND**, bất kể ngôn ngữ giao diện: đổi ngôn ngữ không được đổi ngày "hôm nay" hay đơn vị tiền.

| Loại dữ liệu | Hiển thị (`vi-VN`) | Ví dụ |
|---|---|---|
| Ngày (`LocalDate`) | `dd/MM/yyyy` | 01/12/2026 |
| Thời điểm (`Instant`, UTC) | đổi sang `Asia/Ho_Chi_Minh`, `dd/MM/yyyy HH:mm` | 26/11/2026 14:05 |
| Diện tích (`BigDecimal`) | 2 chữ số thập phân, dấu phẩy thập phân, kèm m² | 74,50 m² |
| Tiền VND | số nguyên, dấu chấm phân cách hàng nghìn, kèm ₫ | 1.250.000 ₫ |
| Số lượng | dấu chấm phân cách hàng nghìn | 9.842 |

**Khoảng hiệu lực `[validFrom, validTo)`** là chỗ dễ sai nhất. `validTo` là ngày *đầu tiên không còn* hiệu lực, nên:

- Ngày kết thúc hiển thị = `validTo − 1 ngày`. Ví dụ `[2026-12-01, 2027-01-01)` hiển thị "01/12/2026 – 31/12/2026".
- `validTo = null` hiển thị "01/12/2026 – nay" kèm badge "Đang hiệu lực".
- `validFrom` sau hôm nay hiển thị badge "Đã lên lịch".
- Khi người dùng chọn "Xem tại ngày", badge trạng thái tính theo **ngày đang xem**, không theo hôm nay.
- "Hôm nay" luôn tính theo `Asia/Ho_Chi_Minh` (L-14), không theo giờ máy người dùng.
- **Không bao giờ hiển thị `validTo` thô làm ngày kết thúc.**

Khi gửi lên server: ngày gửi dạng `YYYY-MM-DD`, tiền và diện tích gửi dạng chuỗi số để giữ đúng `BigDecimal`. Thành tiền của dòng hóa đơn luôn do server tính; client không gửi. Riêng khi ghi nhận thu, contract yêu cầu gửi `totalAmount` bằng tổng các khoản phân bổ: client cộng các số nguyên đồng (bằng `BigInt`, không qua số thực) để người dùng thấy tổng trước khi lưu, và server kiểm tra lại (`PAYMENT_AMOUNT_MISMATCH`).

Người dùng nhập tiền được dạng `1.500.000`, `1,500,000` hay `1500000`; client bỏ dấu phân cách trước khi gửi. Đơn giá phí có thể lẻ tới 4 chữ số thập phân nên hiển thị tối đa 4 chữ số lẻ; mọi số tiền khác hiển thị nguyên đồng.

## 7. Thành phần

### 7.1. Khung ứng dụng

- **Header** (nền trắng, kẻ dưới `--bm-border-strong`): ô logo navy chứa hình trăng trắng, chữ "BlueMoon", phụ đề "Quản lý chung cư". Bên phải: chip vai trò, avatar chữ cái, tên đăng nhập, liên kết "Đăng xuất".
- **Sidebar**: chia nhóm "Nghiệp vụ" / "Quản trị" theo vai trò. Mục đang chọn có nền `--bm-primary-tint`, chữ `--bm-primary-hover` đậm, `aria-current="page"`. Không dùng thanh màu bên trái.
- Menu hiển thị theo vai trò và trạng thái tài khoản. Ẩn mục không có quyền chỉ để gọn giao diện; **server vẫn là nơi kiểm tra quyền thật**.
- Ở màn hình hẹp, sidebar xếp lên trên nội dung (flex-wrap), không dùng `100vh` hay sidebar dính.
- Nên chừa sẵn chỗ trong menu cho Thu phí, Đóng góp, Báo cáo (BM-010..018), để khi backend có thì không phải làm lại điều hướng.

### 7.2. Nút

| Loại | Kiểu | Dùng khi |
|---|---|---|
| Chính | nền `--bm-primary`, chữ trắng 15px/600 | Một hành động chính mỗi vùng (vd "Tạo căn hộ mới") |
| Phụ | nền `--bm-primary-tint`, chữ `--bm-primary-hover` | Hành động phụ (vd "Áp dụng" bộ lọc) |
| Liên kết | chữ `--bm-primary` 600, không nền | "Xem", "Trước", "Sau" |
| Phá hủy | nền `--bm-danger-fg`, chữ trắng | **Chỉ** trong hộp xác nhận thao tác không hoàn tác được |

Nút chỉ có icon phải có `aria-label`.

### 7.3. Form

- Nhãn đặt trên ô nhập, liên kết bằng `<label for>`.
- Khi lỗi: viền ô `--bm-danger-fg` 1.5px, ngay dưới ô là icon + thông báo tiếng Việt màu `--bm-danger-fg`. Không chỉ đổi màu viền.
- Field bị khóa theo nghiệp vụ thì `disabled` và có chú thích lý do. Ví dụ: căn `ACTIVE` khóa "Loại căn" và "Diện tích tính phí", nhưng vẫn gửi giá trị hiện có lên server (docs/api/property.md).
- Form có trường `version` (chống ghi đè) phải giữ `version` lấy từ lần đọc gần nhất và gửi kèm.

### 7.4. Bảng

- Dùng `<caption>` để ghi "Hiển thị x–y trong N …"; tiêu đề cột có `scope="col"`; mã chính của dòng là `<th scope="row">`, đậm, màu `--bm-heading`.
- Cột số căn phải, `tabular-nums`. Liên kết hành động có phần chữ ẩn cho trình đọc màn hình (vd "Xem<span class=sr-only> căn A-0803</span>").
- Bảng rộng nằm trong hộp `overflow-x: auto`, không bóp cột.
- Bộ lọc, bảng và phân trang nằm chung một thẻ.

### 7.5. Phân trang

Theo `PageResponse` dùng chung của backend: `items`, `page` (bắt đầu từ 0), `size`, `totalElements`, `totalPages`. Mặc định `size = 20`, tối đa 100. Hiển thị cho người dùng: "trang `page + 1` trong `totalPages`". Không gửi `size` ngoài khoảng 1..100, vì server sẽ trả `INVALID_PAGE`.

### 7.6. Badge

- **Badge trạng thái**: 13px/600, bo tròn, có chấm đặc (hiệu lực) hoặc chấm rỗng (nháp/đóng/hủy) trước chữ.
- **Badge đếm**: 12px/700, nền `--bm-primary`, chữ trắng.

### 7.7. Thông báo, trạng thái rỗng, đang tải

- **Thông báo** (banner) nằm đầu vùng nội dung, có icon + tiêu đề + mô tả + hành động nếu có. Chỉ dùng warning/danger cho cảnh báo và lỗi; thông báo thường dùng primary-tint.
- **Trạng thái rỗng**: nói rõ vì sao rỗng ("Chưa có căn nào khớp bộ lọc") và hành động tiếp theo nếu người dùng có quyền.
- **Đang tải**: khung xương (skeleton) giữ đúng bố cục bảng, không dùng spinner toàn trang.

## 8. Xử lý lỗi từ API

Backend trả lỗi theo `ProblemDetail` (docs/conventions.md mục 2). Quy tắc hiển thị:

1. Lấy mã lỗi bằng `const errorKey = body.errorCode ?? body.code` (theo docs/api/property.md và residency.md, trong thời gian handler còn trả cả hai khóa).
2. Ánh xạ `errorKey` sang khóa dịch `error.<errorKey>`, ví dụ `error.UNIT_VERSION_CONFLICT`. **Không hiển thị `detail` trực tiếp**: quy ước nhóm để `detail` bằng tiếng Anh, và nó không đổi theo ngôn ngữ người dùng chọn.
3. `VALIDATION_FAILED` có thêm `errors` (tên field → thông báo): đặt thông báo dưới đúng ô nhập theo mục 7.3.
4. Không có mã, hoặc mã chưa có khóa dịch, thì dùng câu chung theo status (khóa `error.http.<status>`; bản `vi` như sau):

| Status | Câu hiển thị | Ghi chú |
|---|---|---|
| 400 | Dữ liệu chưa hợp lệ, vui lòng kiểm tra lại. | |
| 401 | — | Thử refresh token một lần; thất bại thì về trang đăng nhập. Một số lỗi đăng nhập (vd tài khoản bị khóa tạm) không có `code`, khi đó phân biệt theo `title`. |
| 403 | Bạn không có quyền thực hiện thao tác này. | |
| 404 | Không tìm thấy dữ liệu. | |
| 409 | Dữ liệu đã thay đổi hoặc xung đột với bản ghi khác. | Riêng mã `*_VERSION_CONFLICT`: banner danger "Bản ghi vừa được người khác cập nhật" kèm nút "Tải lại dữ liệu". Không tự ghi đè. |
| 422 | Yêu cầu không hợp lệ. | |
| 5xx | Hệ thống đang gặp sự cố, vui lòng thử lại sau. | Không hiển thị chi tiết kỹ thuật. |

## 9. Trợ năng

- Chữ đạt tương phản ≥ 4,5:1; viền ô nhập và thành phần giao diện ≥ 3:1.
- Dùng phần tử thật (`<button>`, `<a href>`, `<input>` + `<label>`), không gắn `onClick` lên `<div>`.
- Điều hướng hoàn toàn bằng bàn phím được; focus luôn nhìn thấy (mục 4.4).
- SVG trang trí có `aria-hidden="true"`; SVG mang nghĩa có `role="img"` và `aria-label`.
- Không dựa vào màu đơn thuần (mục 3.2).

## 10. Mẫu tương tác theo nghiệp vụ — **PROPOSED**

Rút ra từ luật trong docs/domain.md. Chưa chốt, chưa có mockup:

| Mẫu | Nội dung | Luật liên quan |
|---|---|---|
| Xem tại ngày | Ô chọn ngày trên header, mặc định hôm nay; mọi màn hình gửi `effectiveOn`. Có nút nhanh "ngày 01 tháng này / tháng sau". | O-06, L-04, L-14 |
| Dòng thời gian hiệu lực | Ba làn Sở hữu / Chịu phí / Hộ đang ở trên một trục ngày; lịch tương lai vẽ nét đứt; nút "Hủy lịch" chỉ bật ở bước cuối chuỗi. | O-06, BM-008d, BM-009b |
| Hồ sơ căn / hồ sơ người | Tổ chức theo đối tượng thay vì theo module; tìm trước rồi mới tạo, để tránh trùng Person. | domain.md mục 3 |
| Xem trước hệ quả | Trước khi chuyển nhượng, đổi chủ hộ hay đóng hộ: hiện bảng "Trước → Sau" và kiểm tra tổng % đồng sở hữu ≤ 100. | O-06, BM-008c, BM-009 |

## 11. Không làm

- Viết cứng chữ hiển thị trong component. Mọi chữ, kể cả `aria-label` và tiêu đề trang, đi qua khóa dịch (mục 12).
- Gradient, emoji, thẻ có viền màu bên trái, hiệu ứng kính mờ.
- Vàng/đỏ ngoài vai trò ở mục 3.2.
- Bảng màu mặc định của thư viện UI (indigo/slate kiểu Tailwind hay shadcn) khi chưa đổi sang token ở mục 3.1.
- Hiển thị mã enum, `detail` tiếng Anh, stack trace hay tên bảng/cột cho người dùng.
- Dark mode trong V1 (chưa có nhu cầu).

> [!NOTE]
> **Ngoại lệ giao diện theo mùa (`data-theme="noel"`):** Hệ thống cung cấp theme Noel tùy chọn qua `ThemeToggle` (có hiệu ứng tuyết rơi, viền lễ hội `--bm-noel-*`), **không bật mặc định**. Theo [ADR-001](../docs/decisions/ADR-001-full-audit-and-refactor.md), theme mặc định luôn là **`default` (C3 · Ban ngày)** để đảm bảo đúng quy tắc màu ở mục 3.2.

## 12. Đa ngôn ngữ (i18n)

Yêu cầu có i18n từ đầu: **CONFIRMED** 2026-11-26. Chi tiết kỹ thuật dưới đây đã áp dụng trong khung frontend; vẫn **PROPOSED** cho tới khi nhóm review.

| Hạng mục | Quy ước |
|---|---|
| Ngôn ngữ | `vi` là mặc định và là bản gốc; `en` là bản dịch đầy đủ. Nếu runtime thiếu khóa thì dùng bản `vi` (`fallbackLng`), không bao giờ hiện tên khóa ra màn hình. |
| Thư viện | `react-i18next` (i18next). |
| Vị trí file | `frontend/src/i18n/locales/vi.ts` (bản gốc) và `en.ts`. Dùng file `.ts` thay vì `.json` để TypeScript kiểm tra cấu trúc khóa. Khi file quá dài thì tách theo khu vực (`common`, `units`…) nhưng giữ cùng cách kiểm tra. |
| Đặt tên khóa | `<khu vực>.<màn hình>.<phần tử>`, ví dụ `units.list.title`, `units.list.createButton`. Tên khóa mô tả vai trò của chữ, không chép lại câu chữ. |
| Không ghép chuỗi | Dùng tham số: `"Hiển thị {{from}}–{{to}} trong {{total}} căn"`. Không cộng chuỗi, vì mỗi ngôn ngữ có thứ tự từ khác nhau. |
| Số nhiều | Dùng cơ chế plural của i18next (`_one` / `_other`). Tiếng Việt không chia số nhiều nhưng tiếng Anh có, nên phải chuẩn bị từ đầu. |
| Định dạng | Ngày, số, tiền định dạng bằng `Intl` theo locale (mục 6). Múi giờ cố định `Asia/Ho_Chi_Minh`, tiền cố định VND. |
| Không dịch | Dữ liệu người dùng nhập: họ tên, mã căn, mã hộ, CCCD, ghi chú, lý do từ chối. |
| Trợ năng | `aria-label`, chữ ẩn cho trình đọc màn hình và `<title>` trang đều là khóa dịch. `<html lang>` đổi theo ngôn ngữ đang chọn. |
| Chọn ngôn ngữ | Nằm trong menu tài khoản trên header, lưu ở `localStorage`. Chưa chọn thì dùng `vi`, không tự đoán theo trình duyệt. |
| Font | Be Vietnam Pro phủ chữ Latin và tiếng Việt. Nếu sau này thêm ngôn ngữ không dùng chữ Latin thì bổ sung font dự phòng vào font stack. |
| Kiểm tra | `en.ts` có kiểu `Translation` suy ra từ `vi.ts`, nên thiếu hoặc thừa khóa thì `npm run build` báo lỗi (TS2741). `src/i18n/i18next.d.ts` bật kiểm tra khóa trong component: gõ sai khóa là build lỗi. Khóa truyền dưới dạng biến dùng kiểu `PlainKey` (chỉ khóa không có tham số). Khóa dựng từ enum như `enum.RoleCode.${role}` vẫn được kiểm tra vì `role` có kiểu union; chỉ mã lỗi từ server là không kiểm tra được và luôn qua `i18n.exists`. |
