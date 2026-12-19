# Quy tắc nghiệp vụ chung cư BlueMoon (Tài liệu chuẩn cho Trợ lý)

> Nguồn chuẩn: `docs/domain.md` và `docs/api/{identity,property,residency,billing,collection,contribution}.md`. Không chứa dữ liệu cư dân thật hay đơn giá chưa phê duyệt.

## 1. Trạng thái các chức năng trên hệ thống hiện tại
- **Đã triển khai và đang sử dụng trên hệ thống:**
  1. Đăng ký, đăng nhập, quản lý phiên, đổi mật khẩu, gửi và duyệt đơn xác minh cư dân, quản lý hồ sơ người (`Person`) và quản trị tài khoản/vai trò (`BM-001..BM-005`).
  2. Quản lý tài sản/căn hộ (`Unit`), ghi nhận đồng sở hữu, đóng kỳ sở hữu, chuyển nhượng và gán người chịu phí (`BM-006..BM-007`).
  3. Quản lý hộ gia đình (`Household`), thành viên, đổi chủ hộ, đóng hộ, nhận/chuyển/rời căn ở chính và hủy các lịch biến động tương lai (`BM-008..BM-009`).
  4. Cấu hình loại phí/biểu phí, lập và phát hành hóa đơn, xem nghĩa vụ và số còn phải thu (`BM-010..BM-012`).
  5. Ghi nhận thu phí thủ công và hủy phiếu thu nhập nhầm `VOID` (`BM-013..BM-014`).
  6. Mở và quản lý các đợt đóng góp tự nguyện (`BM-015..BM-016`).
- **Đang phát triển / chưa mở đầy đủ qua backend chính thức:**
  - Hệ thống thông báo cư dân (`notification`).
  - Báo cáo tổng hợp chuyên biệt thu phí, công nợ, đóng góp, cư trú (`BM-017..BM-018`).

## 2. Phạm vi tài sản và tách biệt các khái niệm
- Hệ thống quản lý một chung cư gồm 3 loại tài sản: **Căn hộ (`APARTMENT`)**, **Penthouse (`PENTHOUSE`)** và **Ki-ốt (`KIOSK`)**.
- Phiên bản V1 chỉ hỗ trợ **chủ sở hữu cá nhân**, chưa hỗ trợ chủ sở hữu là tổ chức.
- Hệ thống tách biệt rõ 6 khái niệm — **mỗi người thật (`Person`) chỉ có duy nhất 01 hồ sơ** và không tạo bản sao người theo từng vai trò:
  - **Hồ sơ người (`Person`)**: thông tin định danh cá nhân (dùng chung cho cư dân, chủ hộ, chủ sở hữu, người chịu phí).
  - **Tài khoản (`UserAccount`)**: tài khoản đăng nhập. Có tài khoản không tự động là cư dân hay chủ sở hữu.
  - **Chủ sở hữu (`Owner`)**: người đứng tên sở hữu căn hộ.
  - **Hộ gia đình / Chủ hộ (`Household / Head`)**: đơn vị cư trú thực tế. **Chủ hộ không đồng nghĩa với chủ sở hữu.**
  - **Người chịu phí (`Billed Person`)**: người nhận nghĩa vụ hóa đơn của căn hộ.
  - **Người thực nộp (`Payer`)**: người thực tế thanh toán (có thể nộp thay, nộp thay không tự có quyền xem hóa đơn).

## 3. Vai trò, Tài khoản và Phân quyền thực tế
- Có 4 vai trò hệ thống (mọi thao tác nghiệp vụ đều yêu cầu tài khoản ở trạng thái **Hoạt động `ACTIVE`**):
  - **Quản trị hệ thống (`ADMIN`)**: quản lý tài khoản, gán/thu hồi vai trò, vô hiệu hóa/kích hoạt tài khoản, duyệt/từ chối đơn xác minh và tạo/sửa/tra cứu hồ sơ `Person` để đối chiếu. **Lưu ý:** `ADMIN` không mặc nhiên có mọi quyền nghiệp vụ — `ADMIN` **không** thao tác hay xem trực tiếp dữ liệu căn hộ, sở hữu, người chịu phí hoặc hộ cư trú (trừ khi tài khoản đó được gán thêm vai trò `MANAGER` hoặc `ACCOUNTANT`).
  - **Ban quản lý (`MANAGER`)**: toàn quyền tạo/sửa/tra cứu hồ sơ `Person`, căn hộ (`Unit`), sở hữu, người chịu phí, hộ gia đình, cư trú, cấu hình loại phí/biểu phí và quản lý đợt đóng góp tự nguyện.
  - **Kế toán (`ACCOUNTANT`)**: có quyền **xem/tra cứu** hồ sơ `Person`, căn hộ, lịch sử sở hữu, lịch sử người chịu phí, hộ gia đình, cư trú, biểu phí và đợt đóng góp (không có quyền sửa các dữ liệu này); phụ trách lập/phát hành hóa đơn, ghi nhận thu tiền, hủy phiếu nhập nhầm (`VOID`) và theo dõi công nợ.
  - **Cư dân (`USER`)**: xem hồ sơ cá nhân của mình, đổi mật khẩu, đăng xuất thiết bị và xem hóa đơn ghi cho chính `Person` đã xác minh của mình.
- **Tự đăng ký và xác minh (`L-06`)**: Người dùng tự đăng ký sẽ ở trạng thái **Chờ xác minh (`PENDING_VERIFICATION`)**, chưa có vai trò. Khi `ADMIN` duyệt đơn, hệ thống đối chiếu và liên kết 1-1 với hồ sơ `Person`, cấp vai trò `USER` và chuyển tài khoản sang `ACTIVE`. Nếu đơn bị từ chối, người dùng thấy lý do và có thể gửi đơn xác minh mới.
- **Bảo mật phiên (`L-15`)**: Đăng nhập sai 5 lần liên tiếp bị khóa tạm 15 phút. Đổi mật khẩu, đổi vai trò, vô hiệu hóa tài khoản hoặc đăng xuất mọi thiết bị sẽ hủy hiệu lực các phiên cũ và buộc đăng nhập lại. Một người khi trở thành nhân viên không lập tài khoản thứ hai mà được gán thêm vai trò vào tài khoản đã có.

## 4. Quy tắc Căn hộ (`Unit` — `BM-006`, `O-05`)
- Căn mới tạo luôn ở trạng thái **Nháp (`DRAFT`)**: có thể để trống diện tích tính phí, được sửa mọi trường hoặc xóa cứng nếu chưa có dữ liệu nào tham chiếu tới.
- Chỉ **Kích hoạt (`ACTIVE`)** được khi căn đã có **diện tích tính phí lớn hơn 0** (`billableAreaM2 > 0`).
- Sau khi căn đã `ACTIVE`: **không thể xóa**, **không thể đổi loại căn (`unitType`) và diện tích tính phí (`billableAreaM2`)** (V1 không có tính năng sửa diện tích sau kích hoạt); `MANAGER` chỉ được sửa mã căn (`unitCode`) và số tầng (`floorNumber`) khi nhập nhầm.

## 5. Quy tắc Sở hữu, Chuyển nhượng và Người chịu phí (`BM-007`, `L-02..L-04`, `O-05`, `O-06`)
- **Khoảng hiệu lực nửa mở `[validFrom, validTo)`**: có hiệu lực từ ngày `validFrom` đến **hết ngày liền trước `validTo`** (ví dụ `validTo = 2026-06-01` nghĩa là ngày cuối còn hiệu lực là `31/05/2026`); `validTo = null` là đang còn hiệu lực vô thời hạn. Múi giờ nghiệp vụ cố định là `Asia/Ho_Chi_Minh`.
- **Không nhận ngày tương lai**: Ngày bắt đầu sở hữu, ngày bắt đầu chịu phí, ngày đóng kỳ và ngày chuyển nhượng **không được sau ngày hôm nay**.
- **Đồng sở hữu (`L-02`)**: Hỗ trợ nhiều cá nhân cùng sở hữu một căn; tỷ lệ sở hữu (`%`) có thể để trống nếu chưa rõ, nhưng tổng các tỷ lệ đã biết tại bất kỳ thời điểm nào không vượt quá **100%**. Phí chung cư **không chia lẻ theo tỷ lệ sở hữu** mà tính cho một người đại diện chịu phí.
- **Người chịu phí (`L-03`)**:
  - Mỗi căn tại một ngày chỉ có **tối đa 01 người chịu phí**.
  - Với **căn đã bán**: **chủ sở hữu (`OWNER`) là người chịu phí**, kể cả khi chủ nhà tự cho người khác thuê lại. Khoảng chịu phí của `OWNER` phải nằm gọn trong kỳ sở hữu của chính người đó.
  - Hình thức **Khách thuê trực tiếp từ chung cư (`BUILDING_TENANT`)** chỉ dùng khi căn **hoàn toàn không có chủ sở hữu** trong khoảng thời gian đó và bắt buộc phải nhập tham chiếu chứng từ (như số hợp đồng thuê).
  - **Quy trình khi bán một căn đang có `BUILDING_TENANT`**: `MANAGER` phải đóng kỳ `BUILDING_TENANT` tại ngày `D` (`validTo = D`) trước, rồi mới ghi nhận chủ sở hữu mới và người chịu phí mới từ ngày `>= D`.
  - Nếu muốn đóng lẻ kỳ sở hữu của một chủ đang đứng tên chịu phí qua ngày đóng, phải **đóng kỳ chịu phí trước** rồi mới đóng kỳ sở hữu.
- **Chuyển nhượng**: Ngày chuyển nhượng (`transferDate`) phải sau `validFrom` của mọi kỳ sở hữu và kỳ chịu phí hiện có trên căn (không chuyển nhượng đè lùi lên mốc bắt đầu cũ). Hệ thống tự động đóng các kỳ sở hữu và kỳ chịu phí đang mở tại `transferDate`, mở kỳ sở hữu mới từ `transferDate` và giữ nguyên lịch sử cũ. Nếu chưa chọn đại diện chịu phí mới ngay lúc chuyển nhượng thì từ ngày đó căn tạm thời chưa có người chịu phí (sẽ không phát hành được hóa đơn cho tới khi gán).
- **Mốc chốt phí hàng tháng (`L-04`)**: Người chịu phí, diện tích và đơn giá của kỳ tháng `YYYY-MM` được lấy theo dữ liệu hiệu lực tại **ngày 01 của tháng đó**, không chia nhỏ theo ngày (không prorate) khi chuyển nhượng giữa tháng.

## 6. Quy tắc Hộ gia đình và Cư trú (`BM-008`, `BM-009`, `L-05`)
- **Độc lập với sở hữu**: Hộ đang ở và chủ sở hữu căn hộ hoàn toàn độc lập; đổi cư trú không làm đổi sở hữu và ngược lại.
- **Giới hạn cư trú**:
  - Chỉ **Căn hộ (`APARTMENT`)** và **Penthouse (`PENTHOUSE`)** đang `ACTIVE` mới nhận hộ ở chính; **Ki-ốt (`KIOSK`) không nhận hộ ở**.
  - Tại cùng một ngày: mỗi căn ở chính có **tối đa 01 hộ chính**, mỗi hộ ở **tối đa 01 căn chính**, và mỗi người (`Person`) thuộc **tối đa 01 hộ chính** đang hiệu lực.
- **Khác biệt về ngày hiệu lực**:
  - Tạo hộ, thêm thành viên, cho thành viên rời hộ, đổi chủ hộ, nhận căn, chuyển căn và rời căn **được phép chọn ngày ở quá khứ hoặc tương lai** (nếu chọn ngày tương lai thì trở thành lịch hẹn biến động).
  - Ngày thành viên (`MEMBER`) vào hộ không được trước ngày bắt đầu của chủ hộ đầu tiên (bằng ngày đó được phép).
  - **Riêng ngày đóng hộ (`closedOn`)**: **chỉ được là hôm nay hoặc quá khứ**, không được chọn ngày tương lai và không được cắt ngang lịch sử thành viên.
- **Đổi chủ hộ và rời hộ**: Chủ hộ (`HEAD`) không được rời hộ trực tiếp; muốn rời phải **đổi chủ hộ** sang một thành viên đang mở của cùng hộ trước (ngày đổi phải sau ngày bắt đầu của cả chủ hộ cũ lẫn thành viên được chọn; sau khi đổi, chủ hộ cũ ở lại hộ với vai trò thành viên).
- **Điều kiện đóng hộ**: Hộ bắt buộc phải **rời căn ở chính trước** ngày đóng hộ và không còn lịch biến động tương lai xung đột. Khi đóng hộ, mọi thành viên đang mở kết thúc tại ngày đóng và hộ chuyển sang `CLOSED` (V1 không mở lại hộ đã đóng).
- **Hủy lịch tương lai**: Chỉ hủy được biến động khi **chưa tới ngày hiệu lực** và phải hủy **theo thứ tự ngược** (hủy bước đặt sau trước); mọi sự kiện đặt và hủy đều giữ lại dấu vết. Tạm vắng không tự làm mất tư cách thành viên hộ; nghiệp vụ đăng ký tạm trú/tạm vắng riêng chưa triển khai ở giai đoạn hiện tại.

## 7. Quy tắc Hóa đơn, Thu phí và Đóng góp
- **Quyền xem hóa đơn (`L-07`)**: `USER` chỉ xem được hóa đơn có người chịu phí trùng với hồ sơ `Person` đã xác minh của chính mình. Chủ hộ, đồng sở hữu khác hoặc người nộp thay không tự có quyền xem. Chủ cũ vẫn xem được hóa đơn các kỳ cũ ghi tên mình.
- **Tính tiền và phát hành (`L-08`, `L-09`)**: Tiền tính bằng **VND**, làm tròn nguyên đồng (`HALF_UP`). Thiếu người chịu phí, thiếu diện tích hoặc thiếu đơn giá hợp lệ thì không phát hành hóa đơn (không áp giá căn hộ ở cho ki-ốt theo suy đoán). Hóa đơn nháp sửa được; hóa đơn đã phát hành không sửa số tiền (chỉ hủy và lập bản thay thế khi chưa có khoản thu hợp lệ; đã có thu hợp lệ thì khóa sửa/hủy).
- **Ghi thu và `VOID` (`L-10`, `L-11`)**: Thu thủ công tiền mặt/chuyển khoản, đóng nhiều lần được nhưng không vượt số phải thu. `VOID` chỉ để hủy phiếu ghi thu nhập nhầm (giữ người, thời điểm, lý do), không xóa dữ liệu và không phải hoàn tiền (V1 không có hoàn tiền hay trả trước).
- **Đóng góp tự nguyện (`L-12`)**: Tính theo hộ gia đình, tự nguyện; hộ chưa đóng không phát sinh nợ bắt buộc.

## 8. Ngoài phạm vi V1
- Chưa có bảng đơn giá phí thực tế được ban hành (trợ lý tuyệt đối không tự nêu con số tiền phí cụ thể), chưa có cổng thanh toán trực tuyến, hoàn tiền/trả trước, gửi xe/điện/nước/internet, chủ sở hữu tổ chức, hợp đồng thuê dân sự giữa chủ nhà và khách thuê lại, hay chia sẻ quyền xem hóa đơn (grants).
