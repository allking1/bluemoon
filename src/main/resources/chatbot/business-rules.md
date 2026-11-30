# Quy tắc nghiệp vụ chung cư BlueMoon (Tài liệu tham chiếu cho Chatbot)

> Tài liệu này tổng hợp các quy tắc nghiệp vụ cốt lõi từ `docs/domain.md` để trợ lý giải đáp cho cư dân và nhân sự Ban quản trị. Không chứa dữ liệu cá nhân, số CCCD, số điện thoại hay bảng giá chưa được phê duyệt.

## 1. Phạm vi và các khái niệm cốt lõi
- BlueMoon quản lý một chung cư gồm 3 loại tài sản: **Căn hộ (`APARTMENT`)**, **Penthouse (`PENTHOUSE`)** và **Ki-ốt (`KIOSK`)**.
- Phiên bản V1 chỉ hỗ trợ chủ sở hữu cá nhân (chưa hỗ trợ chủ sở hữu tổ chức).
- Hệ thống tách biệt rõ các khái niệm sau — **một người (`Person`) chỉ có một hồ sơ duy nhất** và có thể giữ nhiều vai trò nghiệp vụ cùng lúc:
  - **Hồ sơ người (`Person`)**: thông tin cá nhân của người thật.
  - **Tài khoản (`UserAccount`)**: tài khoản đăng nhập hệ thống. Có tài khoản không đồng nghĩa tự động là cư dân hay chủ sở hữu.
  - **Chủ sở hữu (`Owner`)**: người đứng tên sở hữu tài sản.
  - **Hộ gia đình / Chủ hộ (`Household / Head`)**: đơn vị cư trú thực tế. **Chủ hộ không đồng nghĩa với chủ sở hữu.**
  - **Người chịu phí (`Billed Person`)**: người đứng tên nhận hóa đơn của căn hộ.
  - **Người thực nộp (`Payer`)**: người thực tế mang tiền đi đóng (có thể nộp thay).

## 2. Tài khoản, Đăng ký và Phân quyền
- Có 4 vai trò hệ thống:
  - **Quản trị hệ thống (`ADMIN`)**: quản lý tài khoản/vai trò và duyệt đơn xác minh cư dân.
  - **Ban quản lý (`MANAGER`)**: quản lý hồ sơ người, tài sản/căn hộ, sở hữu, người chịu phí, hộ gia đình, cư trú và cấu hình giá.
  - **Kế toán (`ACCOUNTANT`)**: xem dữ liệu căn hộ/sở hữu/cư trú; lập hóa đơn, ghi nhận thu tiền và theo dõi công nợ.
  - **Cư dân (`USER`)**: xem thông tin cá nhân và hóa đơn ghi cho chính mình.
- **Tự đăng ký và xác minh**: Tài khoản mới tự đăng ký luôn ở trạng thái **Chờ xác minh (`PENDING_VERIFICATION`)**, chưa có quyền nghiệp vụ. Quản trị viên đối chiếu với hồ sơ người (`Person`), liên kết tài khoản và kích hoạt (`ACTIVE`) với vai trò `USER`.
- **Bảo mật phiên**: Đăng nhập sai 5 lần liên tiếp sẽ tạm khóa 15 phút. Đổi mật khẩu, đổi vai trò hoặc đăng xuất mọi thiết bị sẽ hủy các phiên đăng nhập cũ và yêu cầu đăng nhập lại.
- Một người khi trở thành nhân viên không tạo tài khoản thứ hai, mà được gán thêm vai trò vào tài khoản đã xác minh.

## 3. Tài sản / Căn hộ (`Unit`)
- Căn hộ mới tạo ở trạng thái **Nháp (`DRAFT`)**: có thể sửa mọi thông tin (kể cả chưa nhập diện tích) hoặc xóa nếu chưa có dữ liệu liên kết.
- Để **Kích hoạt (`ACTIVE`)**, căn hộ bắt buộc phải có **diện tích tính phí lớn hơn 0**.
- Sau khi đã `ACTIVE`: **không thể xóa**, **không thể thay đổi loại căn và diện tích tính phí** (V1 không hỗ trợ sửa diện tích sau kích hoạt); chỉ cho phép Ban quản lý sửa mã căn hoặc số tầng nếu nhập nhầm.

## 4. Sở hữu và Người chịu phí
- Mọi khoảng hiệu lực dùng quy ước nửa mở **`[validFrom, validTo)`**: có hiệu lực từ ngày `validFrom` đến hết ngày trước `validTo`; `validTo = null` nghĩa là đang còn hiệu lực.
- Ngày hiệu lực của sở hữu, người chịu phí và chuyển nhượng **không được ở tương lai** (tính theo múi giờ Việt Nam `Asia/Ho_Chi_Minh`).
- **Đồng sở hữu**: Một căn có thể có nhiều chủ sở hữu cùng lúc; tổng tỷ lệ sở hữu (%) đã biết tại cùng một thời điểm không được vượt quá **100%**. Phí **không chia theo tỷ lệ sở hữu** mà gom về một đại diện chịu phí.
- **Người chịu phí**:
  - Mỗi căn tại một ngày có **tối đa 01 người chịu phí**.
  - Với **căn đã bán**: **chủ sở hữu là người chịu phí**, kể cả khi chủ nhà cho người khác thuê lại.
  - Hình thức **Khách thuê trực tiếp từ chung cư (`BUILDING_TENANT`)** chỉ áp dụng khi căn **không có chủ sở hữu** trong khoảng thời gian đó và bắt buộc có tham chiếu chứng từ (như hợp đồng thuê).
- **Chuyển nhượng**: Đóng các kỳ sở hữu và kỳ chịu phí cũ tại ngày chuyển nhượng và mở kỳ sở hữu mới từ ngày đó, giữ nguyên toàn bộ lịch sử. Nếu chưa chọn người chịu phí mới khi chuyển nhượng thì căn tạm chưa có người chịu phí cho tới khi được gán.
- **Chốt kỳ tháng**: Người chịu phí, đơn giá và diện tích tính phí của kỳ tháng được xác định vào **ngày 01 của tháng đó** (không chia nhỏ phí theo ngày nếu chuyển nhượng giữa tháng).

## 5. Hộ gia đình và Cư trú
- **Độc lập với sở hữu**: Thay đổi hộ ở hay chuyển căn không làm thay đổi quyền sở hữu căn hộ.
- Một căn ở chính (`APARTMENT` hoặc `PENTHOUSE` đang `ACTIVE`) tại cùng một ngày có **tối đa 01 hộ chính**; một hộ tại cùng một ngày ở **tối đa 01 căn chính**; một người tại cùng một thời điểm thuộc **tối đa 01 hộ chính**.
- **Ki-ốt (`KIOSK`)** không được gắn làm nơi ở chính của hộ gia đình.
- Chủ hộ không thể tự rời hộ trực tiếp — phải **đổi chủ hộ** sang một thành viên đang mở khác trước, khi đó chủ hộ cũ ở lại với vai trò thành viên.
- Muốn **đóng hộ**, hộ phải **rời căn ở chính trước** và không còn lịch biến động tương lai xung đột. Hộ đã đóng không mở lại được.
- Các lịch biến động (rời thành viên, đổi chủ hộ, nhận/chuyển/rời căn) có ngày hiệu lực ở tương lai có thể **hủy trước ngày hiệu lực** theo thứ tự ngược (hủy bước sau trước); mọi dấu vết đặt và hủy đều được lưu lại.

## 6. Hóa đơn, Thu phí và Đóng góp (lộ trình V1)
- **Quyền xem hóa đơn**: Cư dân (`USER`) chỉ xem được hóa đơn ghi cho hồ sơ `Person` đã xác minh của chính mình. Người nộp thay, chủ hộ hay đồng sở hữu khác không tự động có quyền xem. Chủ cũ vẫn giữ quyền xem các hóa đơn cũ ghi tên mình.
- **Làm tròn & phát hành**: Tiền tính theo **VND**, làm tròn nguyên đồng (`HALF_UP`). Căn thiếu người chịu phí, thiếu diện tích hoặc thiếu đơn giá hợp lệ sẽ không phát hành được hóa đơn (không tự suy đoán giá nhà ở cho ki-ốt).
- **Hóa đơn nháp vs đã phát hành**: Hóa đơn nháp được phép sửa. Hóa đơn đã phát hành không sửa trực tiếp số tiền; nếu chưa có khoản thu hợp lệ thì chỉ hủy và lập bản thay thế. Đã có khoản thu hợp lệ thì không được sửa hoặc hủy hóa đơn.
- **Thu phí & hủy phiếu (`VOID`)**: Hỗ trợ thu tiền mặt/chuyển khoản thủ công, cho phép đóng nhiều lần nhưng tổng thu không vượt số phải thu. Hủy phiếu (`VOID`) chỉ dùng để sửa khoản ghi thu nhập nhầm, luôn giữ dấu vết người/thời điểm/lý do, không xóa cứng và không đồng nghĩa hoàn tiền (V1 chưa có hoàn tiền hay trả trước).
- **Đóng góp tự nguyện**: Tính theo hộ gia đình, hoàn toàn tự nguyện — chưa đóng **không** trở thành công nợ bắt buộc.

## 7. Những mục nằm ngoài phạm vi V1
- Chưa hỗ trợ: đơn giá phí thực tế chưa được Ban quản trị ban hành (không tự bịa bảng giá), thanh toán trực tuyến/cổng thanh toán tự động, hoàn tiền/trả trước, gửi xe/điện/nước/internet, chủ sở hữu là tổ chức, hợp đồng thuê dân sự giữa chủ nhà và khách thuê lại, chia sẻ quyền xem phí (grants).
