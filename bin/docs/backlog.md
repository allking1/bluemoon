# Product Backlog BlueMoon

**Nguồn trạng thái công việc duy nhất trong bộ tài liệu v0.2.** Tất cả item đang Draft; chưa có story backend nào được triển khai hoặc đạt DoD. Sprint bên dưới là dự báo, không phải phạm vi đã cam kết.

Product Goal và điểm mở: [domain.md](domain.md). DoD: [testing.md](testing.md). Developers chia nhỏ/ước lượng sau khi refine; chưa có story point, velocity hoặc owner được tự gán.

## 1. Danh sách có thứ tự ban đầu

| ID | Item / giá trị | Loại | Sprint dự báo | Ưu tiên đề xuất | Trạng thái |
|---|---|---|---|---|---|
| BM-001 | Nền chạy ứng dụng, migration, MySQL test và CI phục vụ Identity | Enabler | 1 | Cao | Draft |
| BM-002 | Đăng nhập bằng credential và nhận access JWT đúng quyền | Story | 1 | Cao | Draft |
| BM-003 | Duy trì/kết thúc phiên qua refresh rotation và logout | Story | 1 | Cao | Draft |
| BM-004 | Xem danh tính hiện tại và đổi mật khẩu theo policy | Story | 1 | Cao | Draft |
| BM-005 | Tự đăng ký account và xử lý trạng thái chờ duyệt | Story ứng viên | 1 hoặc sau | Cần chốt phạm vi | Draft |
| BM-006 | Tạo/tra cứu/cập nhật tài sản với dữ liệu hợp lệ | Story | 2 | Cao | Draft |
| BM-007 | Quản lý quan hệ sở hữu và chuyển nhượng theo ngày | Item cần chia nhỏ | 2 | Cao | Draft |
| BM-008 | Quản lý hộ, người/thành viên và chủ hộ | Item cần chia nhỏ | 3 | Cao | Draft |
| BM-009 | Ghi nhận nơi ở và biến động cư trú có lịch sử | Item cần chia nhỏ | 3 | Cao | Draft |
| BM-010 | Cấu hình loại phí/policy áp dụng có hiệu lực | Story | 4 | Cao | Draft |
| BM-011 | Lập hóa đơn theo kỳ từ dữ liệu hợp lệ | Story | 4 | Cao | Draft |
| BM-012 | Xem chi tiết nghĩa vụ và số còn phải thu đúng quyền | Story | 4 | Cao | Draft |
| BM-013 | Ghi nhận thu phí thủ công và phân bổ/biên nhận | Story | 5 | Cao | Draft |
| BM-014 | VOID ghi thu nhập nhầm có dấu vết, không hoàn tiền | Story | 5 | Cao | Draft |
| BM-015 | Mở và quản lý đợt đóng góp tự nguyện | Story | 6 | Trung bình | Draft |
| BM-016 | Ghi nhận đóng góp đúng đối tượng/đợt | Story | 6 | Trung bình | Draft |
| BM-017 | Báo cáo thu, còn phải thu và đóng góp có thể đối chiếu | Story | 7 | Cao | Draft |
| BM-018 | Tra cứu/tổng hợp hộ và cư trú theo filter đã chốt | Story | 7 | Trung bình | Draft |
| BM-019 | Kịch bản dùng API tích hợp và hướng dẫn bàn giao | Enabler | 7 | Trung bình | Draft |
| BM-020 | Hướng dẫn triển khai/backup/restore tối thiểu đã kiểm chứng | Enabler | 7 | Trung bình | Draft |

BM-007/BM-008/BM-009 chưa đủ nhỏ để mặc định đưa nguyên item vào sprint. Phải tách thành các hành vi độc lập, ví dụ xem sở hữu -> ghi nhận -> chuyển nhượng; không tách kiểu entity sprint này, service sprint sau.

## 2. Acceptance draft: Identity

**BM-001 - Nền thực thi**

- Với cấu hình local hợp lệ, ứng dụng kết nối MySQL và migration chạy từ DB trống; không có secret trong repo.
- Có cơ chế test DB cô lập và bằng chứng discovery test thật; CI gọi đúng kiểm tra, không bỏ qua test bắt buộc.
- Ghi lại JDK/MySQL, profile, lệnh và cách bootstrap account test/admin an toàn. Chưa chọn dependency bằng một danh sách giả định.

**BM-002 - Đăng nhập**

- Người dùng có account hợp lệ đăng nhập được; credential sai hoặc account không được phép bị từ chối với hợp đồng lỗi không lộ thông tin nhạy cảm.
- Token không hợp lệ/hết hạn bị từ chối; protected API kiểm tra auth và role/quyền đã thống nhất.
- Không có plaintext password hoặc token/secret trong log/response ngoài dữ liệu được thiết kế trả cho client.

**BM-003 - Refresh và logout**

- Refresh hợp lệ duy trì phiên theo policy; hết hạn/đã thu hồi bị từ chối.
- Với rotation được chọn, token đã dùng không tạo thêm phiên hợp lệ khi retry đồng thời; hành vi reuse đã được quyết định và có test.
- Logout thu hồi đúng phạm vi phiên đã chốt. Tài liệu nói đúng thời gian hiệu lực còn lại của access JWT; không hứa thu hồi tức thời nếu thiết kế không có cơ chế đó.

**BM-004 - Danh tính hiện tại và đổi mật khẩu**

- Người dùng xem thông tin account của mình theo DTO an toàn, không nhận password hash hoặc dữ liệu account khác.
- Đổi mật khẩu yêu cầu điều kiện xác minh đã chốt; password mới được encode, token/phiên cũ được xử lý theo O-02.

**BM-005 - Tự đăng ký/duyệt, tùy chọn**

- Account mới có trạng thái và quyền giới hạn theo policy; không tự liên kết Person hoặc tự cấp role tin cậy từ request.
- Người có quyền xử lý trạng thái hợp lệ; duplicate/race và trường hợp bị từ chối được kiểm chứng.
- Đăng ký/ADMIN duyệt là baseline sản phẩm L-06; chỉ việc có chọn vào Sprint 1 còn tùy O-03/capacity. O-04 và nguồn đối chiếu phải rõ; chưa mặc định cần bảng verification/audit riêng.

## 3. Acceptance draft: Property và Residency

**BM-006:** tài sản có định danh/loại/diện tích theo L-01/L-04; không sửa diện tích sau ACTIVE; validation/constraint, phân trang và quyền đúng. Không tự seed danh sách căn hộ thật.

**BM-007:** xem/ghi nhận/chuyển nhượng theo L-02/L-03 và chi tiết O-05/O-06 được chốt; lịch sử không bị ghi đè; có test ngày biên/concurrency phù hợp. Giữ đồng sở hữu, một đại diện và không chia phí theo tỷ lệ; không thêm chủ tổ chức. BUILDING_TENANT phải có bằng chứng nghiệp vụ, không suy từ thiếu ownership.

**BM-008:** quản lý hộ/thành viên/chủ hộ theo O-04/O-07; không sinh nhiều bản sao người cho các vai trò; không xem chủ hộ là chủ sở hữu. Sau refine cần tách phạm vi nhỏ hơn.

**BM-009:** ghi nhận/chuyển/rời nơi ở và biến động theo rule đã chốt; tra cứu lịch sử đúng ngày; không sửa sở hữu khi chỉ thay đổi cư trú. Tạm trú/tạm vắng chỉ làm khi chọn rõ phạm vi.

## 4. Acceptance draft: Billing và Collection

**BM-010:** cấu hình policy có đơn vị, đối tượng áp dụng và hiệu lực; sai/thiếu cấu hình không được biến thành phí 0 ngầm định; thay đổi policy không ghi đè số đã phát hành.

**BM-011:** hóa đơn tính từ dữ liệu/rate/ngày chốt hợp lệ với `BigDecimal` và rounding đã xác nhận; lưu đủ snapshot cần giải thích kết quả; retry/đồng thời không tạo trùng nghĩa vụ theo policy.

**BM-012:** USER chỉ xem invoice ghi cho Person đã xác minh của mình theo L-07, nhân viên theo quyền công việc. Số còn phải thu đối chiếu được; không tin tổng từ client; chủ mới/người nộp thay không tự xem invoice của chủ cũ.

**BM-013:** khoản thu có phương thức, số tiền, đối tượng và người ghi nhận tin cậy; biên nhận/phân bổ đúng O-09; retry/double submit không làm tăng tiền hai lần. Trạng thái thu hiển thị nhất quán với billing.

**BM-014:** chỉ người có quyền VOID khoản ghi thu nhập nhầm; nguồn và tổng hợp thay đổi cùng transaction, giữ actor/time/reason, không hard-delete hoặc thay tiền invoice đã phát hành. Không triển khai refund/prepayment hay giảm nợ sau thu ở V1.

## 5. Acceptance draft: Contribution và Reporting

**BM-015:** tạo/quản lý đợt có mục đích/thời gian/trạng thái hợp lệ; không chuyển đóng góp tự nguyện thành phí bắt buộc.

**BM-016:** ghi nhận cho đúng đợt/đối tượng, có nguồn tiền/biên nhận theo contract được chọn; tổng contribution không đếm cùng giao dịch hai lần; người chưa đóng không tự phát sinh công nợ.

**BM-017:** filter kỳ/ngày nhận tiền/trạng thái được định nghĩa; tổng có thể đối chiếu về dữ liệu nguồn, xử lý dữ liệu rỗng/hủy đúng; quyền báo cáo không lộ dữ liệu ngoài phạm vi.

**BM-018:** filter và tiêu chí đếm hộ/người/cư trú có định nghĩa theo ngày/trạng thái; kiểm tra quyền và dữ liệu rỗng; không suy người có tài khoản đều là cư dân.

**BM-019:** API client/kịch bản minh họa dùng dữ liệu giả, chạy được từ hướng dẫn và khớp contract; demo tích hợp không thay test bắt buộc từng sprint. Không xây frontend trong item này.

**BM-020:** hướng dẫn cấu hình, migration, secret, backup và restore phù hợp môi trường thực; diễn tập trên DB thử nghiệm và ghi kết quả trước khi tuyên bố sẵn sàng vận hành. Không tự deploy/public hệ thống chỉ vì có tài liệu.

## 6. Refine và cập nhật

Mỗi item trước khi Ready cần actor/value, acceptance cụ thể (Given/When/Then khi hữu ích), quyết định liên quan, phạm vi API/schema, phụ thuộc và ước lượng của Developers. Owner chỉ ghi khi người thực tế nhận việc. Khi bắt đầu/Review, cập nhật trạng thái trong bảng và thêm liên kết bằng chứng bên dưới item, không tự ghi Done theo kế hoạch.

Nếu chuyển sang issue tracker, giữ ID và liên kết một-một, chọn nơi duy nhất sở hữu trạng thái theo [agile.md](agile.md).
