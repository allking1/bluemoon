# Quy tắc nghiệp vụ hệ thống quản lý chung cư BlueMoon (V1)

> Nguồn chuẩn: `docs/domain.md`, `docs/conventions.md` và `docs/api/{identity,property,residency,billing,collection,contribution,notification,chatbot}.md`. Tài liệu chỉ chứa quy tắc nghiệp vụ đã chốt, không chứa dữ liệu cư dân thật hay bảng đơn giá thực tế.

## 1. Hiện trạng các chức năng trên hệ thống BlueMoon
- **Đã triển khai và đang sử dụng trên hệ thống:**
  1. Tài khoản, xác thực phiên, tự đăng ký, gửi và duyệt đơn xác minh cư dân, quản lý hồ sơ người (`Person`) và quản trị vai trò (`identity`).
  2. Quản lý tài sản/căn hộ (`Unit`), sở hữu, đồng sở hữu, chuyển nhượng và người chịu phí (`property`).
  3. Quản lý hộ gia đình (`Household`), thành viên, đổi chủ hộ, đóng hộ, nhận/chuyển/rời căn ở chính và hủy lịch tương lai (`residency`).
  4. Cấu hình loại phí, lịch sử đơn giá, lập/phát hành/hủy/thay thế hóa đơn, tra cứu nghĩa vụ còn phải thu và xuất Excel (`billing`).
  5. Ghi nhận thu tiền mặt/chuyển khoản thủ công (gồm thu hóa đơn và thu đóng góp), biên nhận phân bổ và hủy phiếu thu nhập nhầm `VOID` (`collection`).
  6. Quản lý các đợt đóng góp tự nguyện theo vòng đời nháp → mở → đóng (`contribution`).
  7. Trung tâm thông báo trong ứng dụng: hộp thư cá nhân, gửi thông báo thủ công theo đối tượng và thông báo hệ thống tự động (`notification`).
  8. Trợ lý hỏi đáp AI trên giao diện web cho tài khoản đang hoạt động (`chatbot`).
- **Chưa triển khai đầy đủ trên backend:**
  - Bộ báo cáo tổng hợp chuyên biệt về thu phí, công nợ, đóng góp và cư trú (`reporting` — `BM-017..BM-018`).

## 2. Khái niệm nền tảng và quy ước chung
- **Tài sản chung cư:** Quản lý 01 chung cư gồm 3 loại tài sản: Căn hộ (`APARTMENT`), Penthouse (`PENTHOUSE`) và Ki-ốt (`KIOSK`). Phiên bản V1 chỉ hỗ trợ **chủ sở hữu cá nhân**, chưa hỗ trợ chủ sở hữu là tổ chức.
- **Tách biệt 7 khái niệm (không nhân bản hồ sơ người):** Mỗi người thật chỉ có **duy nhất 01 hồ sơ người (`Person`)** dùng chung cho mọi quan hệ:
  - **Hồ sơ người (`Person`)**: thông tin định danh cá nhân chuẩn (họ tên, ngày sinh, giới tính, CCCD/CMND, số điện thoại, email).
  - **Tài khoản (`UserAccount`)**: tài khoản đăng nhập hệ thống; có tài khoản không tự đồng nghĩa là cư dân hay chủ sở hữu.
  - **Chủ sở hữu (`Owner`)**: cá nhân đứng tên sở hữu tài sản.
  - **Hộ gia đình / Chủ hộ (`Household / Head`)**: đơn vị cư trú thực tế; **chủ hộ không đồng nghĩa với chủ sở hữu**.
  - **Cư trú (`Occupancy`)**: quan hệ hộ đang ở chính tại một căn hộ/penthouse.
  - **Người chịu phí (`Billed Person`)**: người đứng tên chịu nghĩa vụ trên hóa đơn của căn.
  - **Người thực nộp (`Payer`)**: người thực tế nộp tiền (có thể nộp thay; nộp thay không tự có quyền xem hóa đơn).
- **Thời gian và khoảng hiệu lực:**
  - Múi giờ nghiệp vụ cố định là `Asia/Ho_Chi_Minh` ("hôm nay" tính theo múi giờ này).
  - Khoảng hiệu lực dùng dạng nửa mở **`[validFrom, validTo)`**: có hiệu lực từ ngày `validFrom` đến **hết ngày liền trước `validTo`** (ví dụ `validTo = 2026-06-01` nghĩa là ngày cuối cùng còn hiệu lực là `31/05/2026`); `validTo = null` nghĩa là đang mở chưa kết thúc.
- **Tiền tệ:** Tính bằng **VND**, làm tròn nguyên đồng theo quy tắc `HALF_UP`.

## 3. Vai trò, Tài khoản, Xác minh và Bảo mật phiên (`identity`)
- **Trạng thái tài khoản:**
  - `PENDING_VERIFICATION`: tài khoản tự đăng ký đang chờ xác minh, chưa có vai trò, chưa liên kết `Person`; chỉ xem được thông tin tài khoản cơ bản và lịch sử đơn xác minh của mình.
  - `ACTIVE`: tài khoản đã kích hoạt/xác minh; mọi thao tác nghiệp vụ, hộp thư thông báo và trợ lý AI đều yêu cầu tài khoản ở trạng thái `ACTIVE`.
  - `DISABLED`: bị quản trị viên vô hiệu hóa; chặn đăng nhập và toàn bộ API.
- **4 vai trò hệ thống (một tài khoản có thể có nhiều vai trò; nhân viên không tạo tài khoản thứ hai mà được gán thêm vai trò):**
  - **Quản trị viên (`ADMIN`)**: quản trị tài khoản, gán/thu hồi vai trò, vô hiệu hóa/kích hoạt tài khoản, duyệt/từ chối đơn xác minh, tạo/sửa/tra cứu hồ sơ `Person` để đối chiếu và soạn/phát hành thông báo. **Lưu ý:** `ADMIN` không mặc nhiên có mọi quyền nghiệp vụ — `ADMIN` không trực tiếp xem/sửa căn hộ, sở hữu, cư trú, hóa đơn hay ghi thu trừ khi được gán thêm vai trò `MANAGER` hoặc `ACCOUNTANT`.
  - **Ban quản lý (`MANAGER`)**: tạo/sửa/tra cứu hồ sơ `Person`; toàn quyền quản lý căn hộ, sở hữu, người chịu phí, hộ gia đình, cư trú, loại phí/đơn giá, đợt đóng góp tự nguyện và thông báo; có quyền xem hóa đơn, xuất Excel hóa đơn và xem lịch sử thanh toán.
  - **Kế toán (`ACCOUNTANT`)**: quyền **xem/tra cứu** hồ sơ `Person`, căn hộ, sở hữu, người chịu phí, hộ gia đình, cư trú, loại phí/đơn giá và đợt đóng góp (không sửa các danh mục này); toàn quyền lập/sửa nháp/phát hành/hủy/thay thế hóa đơn, ghi nhận thanh toán, `VOID` phiếu thu nhập nhầm, xuất Excel hóa đơn và soạn/phát hành thông báo.
  - **Cư dân (`USER`)**: xem hồ sơ cá nhân của mình, đổi mật khẩu, đăng xuất thiết bị, xem hộp thư thông báo cá nhân, dùng trợ lý AI, xem và xuất Excel phiếu báo phí cho hóa đơn đã phát hành/đã hủy ghi tên chính `Person` đã xác minh của mình.
- **Tự đăng ký và duyệt xác minh:** Khi cư dân tự đăng ký (tên đăng nhập 3–64 ký tự, mật khẩu 6–20 ký tự, họ tên và mã căn khai báo), hệ thống tạo tài khoản `PENDING_VERIFICATION` kèm đơn xác minh `PENDING`. `ADMIN` đối chiếu giấy tờ để duyệt (liên kết 1-1 với hồ sơ `Person`, cấp vai trò `USER`, chuyển `ACTIVE`) hoặc từ chối kèm lý do (người dùng xem được lý do và có thể gửi đơn xác minh mới).
- **Bảo mật đăng nhập và phiên:**
  - Nhập sai mật khẩu **5 lần liên tiếp** bị tạm khóa **15 phút**.
  - Phiên đăng nhập gồm Access Token (hạn 15 phút) và Refresh Token xoay vòng theo chuỗi phiên (hạn tuyệt đối 7 ngày); nếu phát hiện dùng lại Refresh Token cũ, hệ thống thu hồi ngay toàn bộ chuỗi phiên đó.
  - Đổi mật khẩu, đổi vai trò, vô hiệu hóa tài khoản hoặc đăng xuất mọi thiết bị sẽ vô hiệu hóa toàn bộ phiên cũ và buộc đăng nhập lại.

## 4. Quản lý Căn hộ / Tài sản (`property` — Unit)
- **Tạo mới ở trạng thái Nháp (`DRAFT`):** Mã căn 1–40 ký tự (chữ cái, số, `-`, `_`, tự viết hoa, duy nhất), số tầng từ `-5` đến `200`, loại căn (`APARTMENT`/`PENTHOUSE`/`KIOSK`). Khi còn `DRAFT`, có thể để trống diện tích tính phí, sửa toàn bộ thông tin hoặc xóa cứng nếu chưa có dữ liệu tham chiếu.
- **Kích hoạt (`ACTIVE`):** Bắt buộc phải có **diện tích tính phí lớn hơn 0** (`billableAreaM2 > 0`).
- **Sau khi `ACTIVE`:** Không thể xóa, **không thể sửa loại căn và diện tích tính phí** (V1 không có tính năng sửa hay lưu lịch sử diện tích sau kích hoạt). `MANAGER` chỉ được sửa mã căn và số tầng khi nhập nhầm (hóa đơn đã lập trước đó vẫn giữ snapshot mã căn cũ).

## 5. Sở hữu, Chuyển nhượng và Người chịu phí (`property`)
- **Giới hạn ngày:** Ngày bắt đầu sở hữu, ngày bắt đầu chịu phí, ngày đóng kỳ và ngày chuyển nhượng **không được ở tương lai** so với hôm nay (`Asia/Ho_Chi_Minh`).
- **Đồng sở hữu:** Nhiều cá nhân có thể đồng sở hữu một căn hộ trong cùng khoảng thời gian. Tỷ lệ sở hữu (`%`) có thể để trống nếu chưa rõ, nhưng tổng các tỷ lệ đã khai báo tại bất kỳ thời điểm nào không được vượt quá **100%**. Phí chung cư **không chia lẻ theo tỷ lệ sở hữu** mà chỉ tính cho 01 người đại diện chịu phí.
- **Quy tắc Người chịu phí (mỗi căn tại một ngày tối đa 01 người chịu phí):**
  - **Căn đã bán (`OWNER`):** Chủ sở hữu là người chịu phí, **kể cả khi chủ nhà tự cho người khác thuê lại**. Khoảng chịu phí của `OWNER` phải nằm gọn trong kỳ sở hữu của đúng người đó.
  - **Khách thuê trực tiếp từ chung cư (`BUILDING_TENANT`):** Chỉ áp dụng khi căn **hoàn toàn không có chủ sở hữu** trong khoảng thời gian đó và bắt buộc nhập tham chiếu chứng từ (ví dụ số hợp đồng thuê). Không tự suy ra `BUILDING_TENANT` chỉ vì căn chưa có chủ sở hữu.
  - **Quy trình khi bán căn đang có `BUILDING_TENANT`:** `MANAGER` phải đóng kỳ `BUILDING_TENANT` tại ngày `D` (`validTo = D`) trước, rồi mới ghi nhận chủ sở hữu mới và gán người chịu phí mới từ ngày `>= D`.
  - **Đóng lẻ kỳ sở hữu ngoài chuyển nhượng:** Nếu chủ sở hữu đó đang đứng tên chịu phí vượt qua ngày đóng, bắt buộc **đóng kỳ chịu phí trước** rồi mới đóng kỳ sở hữu.
- **Chuyển nhượng quyền sở hữu:** Ngày chuyển nhượng (`transferDate`) phải sau `validFrom` của mọi kỳ sở hữu và kỳ chịu phí hiện có trên căn (không chuyển nhượng đè lùi lên mốc bắt đầu cũ). Hệ thống tự đóng các kỳ sở hữu và chịu phí đang mở tại `transferDate`, mở kỳ sở hữu mới từ `transferDate` và giữ nguyên lịch sử cũ. Nếu chưa chọn người chịu phí mới ngay khi chuyển nhượng, căn tạm thời chưa có người chịu phí (sẽ không phát hành được hóa đơn cho tới khi gán).
- **Mốc chốt phí hàng tháng:** Người chịu phí, diện tích và đơn giá của kỳ tháng `YYYY-MM` được chốt theo dữ liệu hiệu lực tại **ngày 01 của tháng đó**, không chia nhỏ theo ngày (không prorate) khi chuyển nhượng giữa tháng.

## 6. Hộ gia đình và Cư trú (`residency`)
- **Độc lập với sở hữu:** Quan hệ cư trú (hộ ở) và quan hệ sở hữu hoàn toàn độc lập; đổi hộ ở không làm đổi chủ sở hữu và ngược lại.
- **Giới hạn căn ở chính:**
  - Chỉ **Căn hộ (`APARTMENT`)** và **Penthouse (`PENTHOUSE`)** đang `ACTIVE` mới được gắn hộ ở chính; **Ki-ốt (`KIOSK`) không nhận hộ ở**.
  - Tại cùng một ngày: mỗi căn ở chính tối đa **01 hộ chính**, mỗi hộ ở tối đa **01 căn chính**, và mỗi người (`Person`) thuộc tối đa **01 hộ chính**.
- **Thêm nhân khẩu vào hộ:** Thực hiện 2 bước — tìm (hoặc tạo mới) hồ sơ `Person` trước rồi thêm vào hộ, có thể ghi kèm quan hệ với chủ hộ. Ngày thành viên (`MEMBER`) vào hộ không được trước ngày bắt đầu của chủ hộ đầu tiên (bằng ngày đó được phép).
- **Quy tắc ngày hiệu lực:**
  - Tạo hộ, thêm thành viên, cho thành viên rời hộ, đổi chủ hộ, nhận căn, chuyển căn và rời căn đều **được phép chọn ngày quá khứ hoặc tương lai** (ngày tương lai tạo lịch hẹn biến động, miễn không chồng lấn khoảng hiệu lực).
  - **Riêng ngày đóng hộ (`closedOn`):** Chỉ được là **hôm nay hoặc quá khứ**, không được chọn tương lai và không được cắt ngang lịch sử thành viên.
- **Đổi chủ hộ và rời hộ:** Chủ hộ (`HEAD`) không được rời hộ trực tiếp; muốn rời phải **đổi chủ hộ** sang một thành viên đang mở của cùng hộ trước (ngày đổi phải sau ngày bắt đầu của cả chủ hộ cũ lẫn thành viên được chọn; sau khi đổi, chủ hộ cũ ở lại hộ với vai trò thành viên).
- **Điều kiện đóng hộ:** Hộ bắt buộc phải **rời căn ở chính trước** ngày đóng hộ và không còn lịch tương lai xung đột (nếu có lịch tương lai gây xung đột thì hủy lịch trước rồi mới đóng hộ). Khi đóng hộ, mọi thành viên đang mở kết thúc tại ngày đóng và hộ chuyển sang `CLOSED` (V1 không mở lại hộ đã đóng).
- **Hủy lịch tương lai và tạm vắng:** Chỉ hủy được biến động **chưa tới ngày hiệu lực** và phải hủy theo **thứ tự ngược** (hủy bước đặt sau trước); không sửa trực tiếp ngày hiệu lực, mọi dấu vết đặt/hủy đều được lưu. Tạm vắng không tự làm mất tư cách thành viên hộ; nghiệp vụ đăng ký tạm trú/tạm vắng riêng chưa triển khai ở giai đoạn hiện tại.

## 7. Loại phí, Biểu phí và Hóa đơn (`billing`)
- **Loại phí và đơn giá (`MANAGER` cấu hình; `MANAGER` và `ACCOUNTANT` xem):**
  - Hỗ trợ 4 phương pháp tính: theo diện tích (`AREA_RATE`), theo số lượng (`QUANTITY_RATE`), cố định (`FIXED`) và số tiền nhập ngoài (`EXTERNAL_AMOUNT`, phải là số nguyên VND).
  - Không được đổi phương pháp tính khi loại phí đã có đơn giá hoặc dòng hóa đơn tham chiếu.
  - Đơn giá cấu hình theo loại căn (`unitType`) và khoảng `[validFrom, validTo)` không chồng lấn; cho phép đặt `validFrom` ở quá khứ, hôm nay hoặc tương lai để thiết lập bảng giá trước. Thay đổi đơn giá không làm thay đổi hóa đơn đã phát hành.
- **Lập và phát hành hóa đơn (`ACCOUNTANT` thao tác):**
  - Có thể lập từng hóa đơn nháp (`DRAFT`) theo căn + kỳ `YYYY-MM`, hoặc chạy lập hóa đơn hàng loạt hàng tháng cho các phí bắt buộc đang bật dùng `AREA_RATE`/`FIXED`. Các căn thiếu người chịu phí tại ngày 01, thiếu đơn giá hợp lệ cho đúng loại căn (không tự áp giá căn hộ ở cho ki-ốt), hoặc đã có hóa đơn hủy cần lập bản thay thế sẽ được bỏ qua và báo rõ.
  - Hóa đơn `DRAFT` được sửa hạn nộp, danh sách dòng phí hoặc xóa cứng.
  - Khi phát hành (`DRAFT → ISSUED`): khóa sửa số tiền; trạng thái thanh toán theo dõi theo 3 mức: Chưa thu (`UNPAID`), Thu một phần (`PARTIALLY_PAID`), Đã thu đủ (`PAID`).
  - **Hủy và thay thế hóa đơn:** Chỉ được hủy (`CANCELLED`, bắt buộc lý do) hoặc lập bản thay thế khi hóa đơn **chưa có khoản thu hợp lệ nào** (`paidAmount == 0`), luôn giữ lại bản cũ để đối chiếu. Hóa đơn đã phát sinh khoản thu hợp lệ thì **bị khóa sửa và khóa hủy**.
- **Quyền xem và xuất Excel hóa đơn:**
  - `USER` chỉ xem và xuất phiếu báo phí `.xlsx` cho hóa đơn ở trạng thái `ISSUED` hoặc `CANCELLED` có người chịu phí trùng đúng `Person` đã xác minh của chính mình (không thấy hóa đơn `DRAFT`). Chủ hộ, đồng sở hữu khác hoặc người nộp thay không tự có quyền xem; chủ cũ vẫn xem được hóa đơn các kỳ cũ ghi tên mình.
  - `MANAGER` và `ACCOUNTANT` xem/lọc toàn bộ hóa đơn, xuất phiếu báo phí từng căn và bảng tổng hợp Excel (dòng tổng cộng không cộng dồn hóa đơn `CANCELLED`).

## 8. Ghi nhận thu tiền và Hủy phiếu thu nhập nhầm `VOID` (`collection`)
- **Quyền hạn:** Chỉ `ACCOUNTANT` (`ACTIVE`) ghi nhận thanh toán và thực hiện `VOID`; `ACCOUNTANT` và `MANAGER` (`ACTIVE`) xem danh sách và chi tiết thanh toán. Cư dân `USER` hiện chưa có màn hình xem danh sách phiếu thu trực tiếp ở module thu tiền, nhưng nhận được thông báo xác nhận thanh toán trong hộp thư và xem trạng thái thanh toán trên hóa đơn của mình.
- **Hình thức và thời điểm thu:** Thu thủ công bằng tiền mặt (`CASH`) hoặc chuyển khoản (`BANK_TRANSFER`, bắt buộc nhập mã tham chiếu ngân hàng; tiền mặt không dùng mã này). Thời điểm nhận tiền (`receivedAt`) không được vượt quá hiện tại; ngày thu hiệu lực (`receivedOn`) quy đổi theo `Asia/Ho_Chi_Minh`.
- **Phân bổ biên nhận và chống ghi trùng:**
  - Một giao dịch thanh toán (`Payment`) có thể chứa nhiều biên nhận (`Receipt`), có thể gộp cả dòng phí hóa đơn (`FEE`) và khoản đóng góp tự nguyện (`CONTRIBUTION`) trong cùng một lần nộp; tổng các biên nhận phải bằng đúng số tiền thực nhận.
  - Cho phép nộp nhiều lần cho một hóa đơn nhưng không vượt quá số còn phải thu.
  - Người thực nộp có thể là `Person` có sẵn hoặc người nộp thay vãng lai (nhập họ tên). Hệ thống chống ghi trùng khi gửi lặp bằng `Idempotency-Key`.
- **Hủy phiếu thu nhập nhầm (`VOID`):** Dùng để hủy giao dịch nhập sai (bắt buộc nhập lý do); giữ nguyên lịch sử người thực hiện/thời điểm/lý do, không xóa cứng và tự động hoàn đảo số đã thu trên dòng hóa đơn tương ứng. **`VOID` không phải là hoàn tiền** — V1 chưa hỗ trợ hoàn tiền (refund), trả trước (prepayment) hay giảm nợ sau thu.

## 9. Đóng góp tự nguyện (`contribution`)
- **Bản chất tự nguyện:** Đóng góp tính theo **hộ gia đình**, hoàn toàn tự nguyện; hộ chưa đóng không phát sinh công nợ hay hóa đơn bắt buộc.
- **Vòng đời đợt đóng góp:** Một chiều `DRAFT → OPEN → CLOSED` (không mở lại sau `CLOSED`). `MANAGER` tạo nháp, sửa khi còn `DRAFT`, mở và đóng đợt; `MANAGER` và `ACCOUNTANT` xem danh sách/chi tiết.
- **Thời hạn và điều kiện mở/đóng:** Dùng khoảng nửa mở `[startsOn, endsOn)` (`endsOn` tùy chọn, nếu có phải sau `startsOn`). `MANAGER` có thể mở đợt trước, đúng hoặc sau `startsOn` miễn chưa hết hạn tại hôm nay (`endsOn == null || endsOn > hôm nay`), và được đóng thủ công bất kỳ lúc nào khi đang `OPEN`.
- **Điều kiện khi ghi nhận thu đóng góp:** Đợt phải đang `OPEN`, ngày thực nhận `receivedOn` nằm trong `[startsOn, endsOn)`, và hộ gia đình có hiệu lực tại `receivedOn` (tính từ ngày bắt đầu chủ hộ đầu tiên đến trước ngày đóng hộ; không bắt buộc hộ đang gắn với một căn ở tại ngày đó, và cho phép ghi nhận lùi ngày trước ngày đóng hộ kể cả khi hộ hiện đã `CLOSED`).

## 10. Thông báo trong ứng dụng (`notification`)
- **Phạm vi Phase 1:** Thông báo nội bộ trong ứng dụng (In-App), chưa gửi email hay đẩy thời gian thực.
- **Hộp thư cá nhân:** Mọi tài khoản `ACTIVE` (cả 4 vai trò) xem được danh sách thông báo của mình, lọc chưa đọc hoặc theo danh mục (chung, bảo trì, xác minh, hóa đơn, thanh toán, đóng góp), xem số chưa đọc và đánh dấu đã đọc từng thông báo hoặc tất cả. Tài khoản `PENDING_VERIFICATION` chưa dùng được hộp thư này (theo dõi kết quả xác minh ở mục đơn xác minh của mình).
- **Thông báo thủ công (`ADMIN`, `MANAGER`, `ACCOUNTANT`):** Tạo nháp (`DRAFT`), sửa/xóa khi còn nháp, hoặc phát hành (`PUBLISHED`, sau phát hành không sửa/xóa được). Lọc người nhận theo: toàn bộ tài khoản `ACTIVE`, theo vai trò, theo tầng, theo căn (chỉ cư dân đang ở, chỉ chủ sở hữu/người chịu phí, hoặc tất cả người liên quan), theo hộ gia đình, hoặc theo tài khoản cụ thể.
- **Thông báo hệ thống tự động (chống gửi trùng):** Hệ thống tự động gửi thông báo khi có đơn xác minh cư dân/được duyệt, khi phát hành hóa đơn (gửi đến tài khoản đang hoạt động của đúng người chịu phí), và khi ghi nhận thanh toán thành công.

## 11. Ngoài phạm vi V1 (hệ thống hiện chưa hỗ trợ)
- Không có bảng đơn giá phí cố định được ban hành sẵn (trợ lý tuyệt đối không tự nêu số tiền phí cụ thể).
- Chưa hỗ trợ: cổng thanh toán trực tuyến/tự động đối soát ngân hàng, hoàn tiền/trả trước/chi tiền, dịch vụ gửi xe/điện/nước/internet, chủ sở hữu là tổ chức, quản lý hợp đồng thuê dân sự giữa chủ nhà và khách thuê lại, chia sẻ quyền xem hóa đơn (`grants`), sửa hoặc xem lịch sử diện tích căn sau khi kích hoạt, đăng ký tạm trú/tạm vắng riêng, gửi email thông báo và bộ báo cáo tổng hợp chuyên biệt (`BM-017..BM-018`).
