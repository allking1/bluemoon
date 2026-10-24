# Cấu trúc package BlueMoon

Đây là khung thư mục để nhóm đặt code đúng vị trí; chưa có lớp nghiệp vụ. Các file `.gitkeep` giữ thư mục rỗng khi đưa lên Git, có thể xóa khi thư mục đã có file thật.

| Thư mục | Trách nhiệm |
|---|---|
| [config](config/) | Cấu hình chung của ứng dụng |
| [security](security/) | Tích hợp Spring Security, xác thực request và ngữ cảnh người gọi |
| [shared/exception](shared/exception/) | Xử lý lỗi dùng chung, advice và mã lỗi chung |
| [shared/time](shared/time/) | Clock và hỗ trợ thời gian dùng chung |
| [identity](identity/) | Person chuẩn, tài khoản, quyền, xác minh và vòng đời token |
| [property](property/) | Tài sản, diện tích và quan hệ sở hữu |
| [residency](residency/) | Hộ, thành viên và lịch sử cư trú |
| [billing](billing/) | Loại phí, chính sách, kỳ và hóa đơn |
| [collection](collection/) | Payment/receipt cho phí và đóng góp, VOID nhập nhầm |
| [contribution](contribution/) | Chiến dịch, đối tượng và kết quả đóng góp tự nguyện |
| [reporting](reporting/) | Tra cứu, tổng hợp và báo cáo từ dữ liệu nguồn |

Mỗi module có cùng khung:

```text
<module>/
  controller/
  service/
  repository/
  entity/
  dto/
    request/
    response/
```

Service xử lý nghiệp vụ và mapping DTO; controller trả `ResponseEntity<DTO>`. Chỉ thêm `mapper/` khi cần helper do service gọi. `shared` chứa kỹ thuật dùng chung, không chứa entity/DTO nghiệp vụ để né ranh giới module. Xem `AGENTS.md` tại root trước khi viết code.
