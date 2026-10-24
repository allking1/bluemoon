# Roadmap theo sprint

**Bản dự báo v0.2, chưa bắt đầu sprint nào.** Backend được viết mới từ khung hiện tại. Nhịp đề xuất: hai tuần/sprint; ngày bắt đầu, capacity và deadline đang OPEN. Không suy ra đây là cam kết giao trong 14 tuần.

## 1. Product Goal và cách đọc

Mục tiêu sản phẩm: ban quản trị có thể quản lý dữ liệu chung cư và thực hiện luồng lập phí -> ghi nhận thu -> xem báo cáo qua backend có phân quyền, số liệu truy nguyên được.

Các sprint dưới đây dự báo thứ tự theo phụ thuộc và giá trị. Mỗi sprint phải tạo một lát cắt API dùng được, gồm thiết kế vừa đủ, implementation, test và tài liệu liên quan. Chỉ Planning mới chọn phạm vi thực tế; sau Review có thể chia nhỏ, đổi ưu tiên hoặc bổ sung sprint dựa trên bằng chứng.

Trạng thái và acceptance của từng item nằm ở [backlog.md](backlog.md); cách làm ở [agile.md](agile.md); chất lượng ở [testing.md](testing.md). Không có giai đoạn test/security chỉ dành riêng cuối dự án.

## 2. Dự báo các sprint

| Sprint | Sprint Goal đề xuất | Increment demo được | Item ứng viên / phụ thuộc |
|---|---|---|---|
| 1 - Identity | Người dùng hợp lệ đăng nhập và truy cập API được bảo vệ, có vòng đời phiên rõ ràng | Account được cấp an toàn -> login -> gọi API bảo vệ -> refresh -> logout/đổi mật khẩu theo policy | BM-001..BM-004; BM-005 tùy chọn sau refine. O-01/O-02 phải chốt |
| 2 - Property | Nhân sự có quyền tra cứu và quản lý tài sản cùng quan hệ sở hữu tối thiểu | Tạo/tra cứu tài sản -> ghi nhận sở hữu hợp lệ -> xem kết quả và lỗi ngày/quyền | BM-006/BM-007; O-04/O-05/O-06, Identity |
| 3 - Residency | Nhân sự có quyền quản lý hộ và ghi nhận thay đổi nơi ở mà vẫn tách biệt sở hữu | Tạo hộ/thành viên -> bố trí nơi ở -> chuyển/rời theo ngày -> tra cứu lịch sử | BM-008/BM-009; O-04/O-07, Property |
| 4 - Billing | Nhân sự có quyền lập khoản phí theo kỳ có thể giải thích được từ dữ liệu đầu vào | Cấu hình policy hợp lệ -> lập hóa đơn cho phạm vi nhỏ -> xem chi tiết/số phải thu, thử retry | BM-010..BM-012; O-06/O-08/O-11, Property |
| 5 - Collection | Nhân sự có quyền ghi nhận thu phí và đối chiếu tiền đã thu với nghĩa vụ | Ghi thu thủ công -> biên nhận/phân bổ -> cập nhật còn phải thu -> kiểm tra retry/VOID; không refund/prepayment | BM-013/BM-014; O-09/O-10, Billing |
| 6 - Contribution | Ban quản trị mở đợt đóng góp tự nguyện và ghi nhận đúng đối tượng, không tạo nợ bắt buộc | Tạo đợt -> ghi đóng góp -> xem tổng theo đợt/hộ, đối chiếu nguồn tiền | BM-015/BM-016; chốt contract ghi nhận tiền, Residency và Collection |
| 7 - Reporting | Ban quản trị trả lời được câu hỏi về thu phí/đóng góp/cư trú bằng số liệu có nguồn | Báo cáo có filter/quyền -> truy nguyên nguồn -> demo luồng sản phẩm tích hợp và hướng dẫn vận hành | BM-017..BM-020; dữ liệu từ các Increment trước |

Tên và Goal là bản đề xuất trước Planning. Các item sở hữu/cư trú/tài chính có thể phải chia thành nhiều story và nhiều sprint nếu quá lớn. Không cắt kiểm tra quyền, transaction hoặc test bắt buộc để giữ nguyên số sprint.

## 3. Điều cần chốt trước Sprint 1

- Vai trò/người đảm nhiệm và capacity; cadence hai tuần có phù hợp không.
- Ma trận quyền v1, cách cấp account khởi đầu; phạm vi có/không có self-registration.
- Access JWT + refresh token: dạng refresh, TTL, truyền/lưu credential, rotation/reuse, logout và thay đổi account/role.
- MySQL version, môi trường test và CI, lựa chọn dependency tối thiểu.
- Tiêu chí demo tối thiểu và DoD của nhóm.

Chi tiết ở [kế hoạch Sprint 1](sprints/sprint-01.md). Không bắt đầu code phần còn chặn bằng quyết định ngầm.

## 4. Quy tắc điều chỉnh dự báo

Sau mỗi Review, cập nhật roadmap dựa trên Increment thật, phản hồi, phần chưa xong và capacity mới. Giữ backlog ID nếu chỉ đổi sprint; khi tách story thì tạo ID mới và ghi quan hệ với item gốc.

Các phụ thuộc có thể được giảm bằng contract nhỏ, nhưng không tạo dữ liệu giả trong sản phẩm để giả lập module đã xong. Test fixture/demo giả phải được ghi rõ.

V2 chỉ đưa vào roadmap khi có yêu cầu: parking, điện/nước/internet, notification mở rộng, tích hợp thanh toán. Chưa dự báo thời gian hoặc dựng trước hạ tầng cho các phần này.
