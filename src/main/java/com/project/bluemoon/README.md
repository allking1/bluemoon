# Cấu trúc package BlueMoon

Các module nghiệp vụ đã triển khai đầy đủ ngoại trừ `reporting/` (đang giữ 6 thư mục rỗng bằng `.gitkeep` cho Sprint 5). Xem thêm [docs/architecture.md](../../../../docs/architecture.md) và [ADR-001](../../../../docs/decisions/ADR-001-full-audit-and-refactor.md).

| Thư mục | Trách nhiệm |
|---|---|
| [config](config/) | Cấu hình chung của ứng dụng |
| [security](security/) | Tích hợp Spring Security, xác thực request và ngữ cảnh người gọi (`CurrentAccount`) |
| [shared/api](shared/api/) | `PageResponse<T>` dùng chung |
| [shared/exception](shared/exception/) | Xử lý lỗi dùng chung (`GlobalExceptionHandler`), mã lỗi và exception chung |
| [shared/time](shared/time/) | `Clock` và hằng múi giờ nghiệp vụ `Asia/Ho_Chi_Minh` |
| [identity](identity/) | Person chuẩn, tài khoản, quyền, xác minh, rate limit auth và vòng đời token |
| [property](property/) | Tài sản, diện tích và quan hệ sở hữu/người chịu phí |
| [residency](residency/) | Hộ, thành viên, lịch sử cư trú, thẻ gửi xe (`BM-024`) và view `/api/v1/units/my` |
| [notification](notification/) | Hộp thư cư dân, phát hành thông báo theo đối tượng và lắng nghe sự kiện `AFTER_COMMIT` |
| [billing](billing/) | Loại phí, chính sách giá, kỳ, hóa đơn và xuất Excel |
| [contribution](contribution/) | Chiến dịch, đối tượng và kết quả đóng góp tự nguyện |
| [collection](collection/) | Payment/receipt cho phí và đóng góp, VOID nhập nhầm và yêu cầu VietQR |
| [chatbot](chatbot/) | Hỏi đáp quy tắc nghiệp vụ/Luật Nhà ở qua Gemini (stateless, không truy cập DB cư dân) |
| [reporting](reporting/) | Khung chờ Sprint 5 (`BM-017`/`BM-018`) |

Mỗi module có cùng khung:

```text
<module>/
  api/          # public interface + class *Impl package-private cho giao tiếp liên module
  controller/
  service/
  repository/
  entity/
  dto/
    request/
    response/
```

Service xử lý nghiệp vụ và mapping DTO; controller trả `ResponseEntity<DTO>`. Chỉ thêm `mapper/` khi cần helper do service gọi. `shared` chứa kỹ thuật dùng chung, không chứa entity/DTO nghiệp vụ để né ranh giới module. Xem `AGENTS.md` tại root trước khi viết code.
