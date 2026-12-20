# Sprint 5 - Báo cáo Backend, Diễn tập Vận hành và Đóng Nợ Kỹ thuật

## 1. Thông tin

- **Trạng thái kế hoạch:** Proposed
- **Ngày bắt đầu / kết thúc và cadence:** chưa xác định (đề xuất 1–2 tuần sau khi nhóm chốt Planning)
- **Product Owner / Scrum Master / Developers:** chưa phân công chính thức trong Planning
- **Capacity, ngày vắng và phụ thuộc môi trường:** chưa có; phụ thuộc bản `main` sau Sprint 4 (`c77d648`)
- **Nguồn trạng thái item:** [backlog.md](../backlog.md)

## 2. Sprint Goal

Ban quản trị đối chiếu được báo cáo tài chính và thống kê cư trú trực tiếp từ API nguồn (không bị giới hạn phân trang client), đồng thời hệ thống hoàn tất diễn tập vận hành backup/restore, tài liệu bàn giao API tích hợp và xử lý dứt điểm các điểm tồn đọng Frontend từ báo cáo Code Review.

## 3. Phạm vi được chọn trong Planning

*(Bản ứng viên đề xuất trước Planning; nhóm xác nhận phạm vi cuối cùng và owner khi họp Planning.)*

| Backlog ID | Hành vi/kết quả | Acceptance / phụ thuộc | Ước lượng nhóm | Owner |
|---|---|---|---|---|
| BM-017 | Xây dựng API báo cáo thu, còn phải thu và đóng góp trong module `reporting/` đối chiếu được về dữ liệu nguồn, kiểm tra quyền chặt | [backlog.md](../backlog.md#5-acceptance--bằng-chứng-kiểm-chứng-bm-015bm-024), [architecture.md](../architecture.md) | Chưa ước lượng | Chưa nhận |
| BM-018 | Xây dựng API tra cứu/tổng hợp hộ, nhân khẩu và cư trú theo ngày/trạng thái trong `reporting/` (không suy tài khoản là cư dân) | [backlog.md](../backlog.md#5-acceptance--bằng-chứng-kiểm-chứng-bm-015bm-024) | Chưa ước lượng | Chưa nhận |
| BM-019 | Hoàn thiện kịch bản dùng API tích hợp (collection/script dữ liệu giả) và hướng dẫn bàn giao khớp contract | Phụ thuộc các `docs/api/*.md` | Chưa ước lượng | Chưa nhận |
| BM-020 (phần còn lại) | Diễn tập backup & restore MySQL trên DB thử nghiệm và ghi bằng chứng; hoàn thiện `deploy/create-admin.ps1` trên Windows; truyền `AUTH_REFRESH_COOKIE_SECURE=true` trong `docker-compose.tls.yml` | [deploy/README.md](../../deploy/README.md) | Chưa ước lượng | Chưa nhận |
| BM-021 (hardening FE) | Sửa `RecordPaymentDialog` chỉ đổi `Idempotency-Key` khi lỗi `4xx`; xóa cache `lookups.ts` khi `logout()`/`endSession()`; bỏ `refreshToken` thừa trong `auth.ts`; gom gọi trùng `unread-count` giữa `AppShell`/`HomePage`; chuyển `disableAccount` sang JSON body | Báo cáo Code Review FE | Chưa ước lượng | Chưa nhận |

- **Ngoài phạm vi Sprint 5:** Các tính năng V2 trong [domain.md](../domain.md#7-ngoài-v1) (gửi email/SSE, thanh toán trực tuyến/đối soát tự động, refund/prepayment, điện/nước/internet). *(Thẻ gửi xe `BM-024` đã triển khai trên `main`.)*

## 4. Kế hoạch thực hiện

Gợi ý chia **3 Track song song** khi nhóm bước vào Planning:

1. **Track 1 — Backend Reporting (`BM-017`, `BM-018`):**
   - Viết contract `docs/api/reporting.md` trước khi code.
   - Triển khai read-model repository & service trong `com.project.bluemoon.reporting` (chỉ đọc tầng dưới, không sửa dữ liệu nguồn, phân quyền qua `CurrentAccount`).
   - Viết unit/HTTP/MySQL integration test đối chiếu tổng số liệu về bảng nguồn (bao gồm case rỗng và `VOID`).
2. **Track 2 — Frontend Hardening & Nối Reporting API (`BM-021`):**
   - Sửa lỗi `Idempotency-Key` tại `RecordPaymentDialog.tsx`, xóa cache `lookups.ts` khi đăng xuất, bỏ field `refreshToken` thừa, loại bỏ request `unread-count` trùng.
   - Chuyển `ReportsPage.tsx` sang gọi API `reporting/` thay vì gom tối đa 30 trang phía client.
3. **Track 3 — Vận hành & Bàn giao (`BM-019`, `BM-020`):**
   - Cập nhật `deploy/docker-compose.tls.yml` bổ sung `AUTH_REFRESH_COOKIE_SECURE=true` và `deploy/README.md` (xóa 2 hạn chế đã xử lý ở PR #25: `secure(false)` và `NoResourceFoundException` 500).
   - Chạy diễn tập `mysqldump` + restore sang DB kiểm chứng và lưu biên bản; kiểm thử `create-admin.ps1` trên Windows.
   - Soạn bộ kịch bản tích hợp `BM-019` dùng dữ liệu giả.

## 5. Acceptance và demo

- Dữ liệu giả đại diện có đủ hóa đơn `ISSUED`/`PARTIALLY_PAID`/`PAID`/`CANCELLED`, khoản thu thường và `VOID`, đợt đóng góp và hộ cư trú qua nhiều mốc ngày.
- Kịch bản demo:
  1. Gọi API `reporting/` so khớp tổng phải thu, đã thu, còn nợ và đóng góp theo kỳ với dữ liệu nguồn; kiểm tra `USER` không truy cập được báo cáo quản trị (`403`).
  2. Mô phỏng timeout `504` khi ghi thu trên FE: bấm lưu lại vẫn dùng cùng `Idempotency-Key`, không tạo khoản thu trùng.
  3. Đăng xuất tài khoản `MANAGER`, đăng nhập `USER` trên cùng tab SPA: cache lookup cũ đã bị xóa sạch.
  4. Chạy backup và restore MySQL theo hướng dẫn `deploy/README.md`, ứng dụng khởi động và truy vấn đúng số liệu trước backup.

## 6. Kiểm chứng và DoD

Áp dụng [DoD](../testing.md#4-definition-of-done-của-increment):
- `./mvnw verify` PASS 100% trên MySQL thật (không tắt/xóa test cũ).
- `npm run lint` và `npm run build` trong `frontend/` PASS không lỗi.
- Có bằng chứng diễn tập backup/restore cho `BM-020` và cập nhật trạng thái trong [backlog.md](../backlog.md).

## 7. Theo dõi thay đổi phạm vi

Chưa có thay đổi (kế hoạch đang ở trạng thái `Proposed`, chờ Sprint 5 Planning).

## 8. Sprint Review

Chưa thực hiện.

## 9. Sprint Retrospective

| Điều cần cải thiện | Hành động cụ thể | Người chịu trách nhiệm | Thời điểm xem lại |
|---|---|---|---|
| Chưa thảo luận | Chưa chọn | Chưa phân công | Chưa đặt |

## 10. Bàn giao sang sprint sau

Chưa có (sẽ cập nhật khi đóng Sprint 5).
