# Roadmap theo sprint

**Cập nhật 2026-12-19 theo tiến độ thực tế trên `main` (`c77d648`).** Bản v0.2 ban đầu dự báo 7 sprint tuần tự (14 tuần) cho giả định làm nối tiếp từng module. Trong thực tế, nhờ có 5 Developers làm việc song song theo ranh giới `<module>.api` (từ Sprint 2), nhóm đã rút gọn và hoàn thành toàn bộ lõi Backend + Web Frontend + Hardening + đóng gói Deploy trong **4 Sprint (`2026-10-24` – `2026-12-19`)**, còn **Sprint 5 (`Proposed`)** cho Backend Reporting và hoàn tất vận hành.

## 1. Product Goal và cách đọc

Mục tiêu sản phẩm: ban quản trị quản lý dữ liệu chung cư và thực hiện luồng lập phí → ghi nhận thu → xem báo cáo qua backend có phân quyền và giao diện web, số liệu truy nguyên được.

Nguyên tắc tổ chức:
- Các Sprint chạy **nối tiếp nhau trên cùng 1 nhánh `main`**; bên trong mỗi Sprint có **nhiều Track chạy song song** theo ranh giới `<module>.api` và hội tụ về 1 Increment tích hợp cuối Sprint.
- Trạng thái từng item nằm duy nhất tại [backlog.md](backlog.md); quy trình Agile ở [agile.md](agile.md); tiêu chí chất lượng ở [testing.md](testing.md).

## 2. Lộ trình 5 Sprint (Thực tế Sprint 1–4 & Đề xuất Sprint 5)

| Sprint | Mốc thời gian | Trạng thái | Sprint Goal | Các Track song song / Item chính | Tài liệu sprint |
|---|---|---|---|---|---|
| **1 - Identity** | `24/10 – 06/11/2026` | **Closed** | Người dùng hợp lệ đăng nhập, duy trì/thu hồi phiên an toàn bằng JWT + refresh rotation; quản trị xác minh và hồ sơ `Person` | `BM-001`..`BM-005` (`Phuc`); khởi động thăm dò `BM-006`/`BM-008` cuối sprint | [sprint-01.md](sprints/sprint-01.md) |
| **2 - Property, Residency & Kiến trúc `.api`** | `07/11 – 25/11/2026` | **Closed** | Quản lý trọn vẹn căn hộ, sở hữu/chuyển nhượng/người chịu phí, hộ khẩu và lịch sử cư trú trên MySQL thật qua hợp đồng `.api` | **3 Track song song:** Property `BM-006..007` (`thanhnguyen4079`), Residency `BM-008..009` (`hunganh`), `shared`/`security`/`identity.api` + MySQL test (`Phuc`, `allking1`) → PR #6, #7 | [sprint-02.md](sprints/sprint-02.md) |
| **3 - Tài chính lõi, Thông báo, Chatbot API & Web GĐ1** | `26/11 – 12/12/2026` | **Closed** | Dùng được Web GĐ1 cho Identity/Property/Residency; hoàn thiện song song lõi Billing, Collection, Contribution, Notification và Chatbot Backend | **5 Track song song:** Web GĐ1 `BM-021a` (`NhatMinh0311`), Identity/Notification `BM-022a..c` (`Phuc`), Contribution `BM-015..016a` (`hunganh`), Billing & Collection `BM-010..014`, `016b` (`thanhnguyen4079`), Chatbot API `BM-023a` (`Ha Tien Khiem`) → PR #8, #9, #11 | [sprint-03.md](sprints/sprint-03.md) |
| **4 - Tích hợp toàn trình, Web GĐ2, Hardening & Deploy** | `13/12 – 19/12/2026` | **Closed** | Toàn hệ thống chạy thật không mock (gồm Excel, thông báo tự động, Chatbot Web), xử lý lỗi bảo mật/concurrency sau review và đóng gói production Docker Compose | **5 Track song song:** Hợp nhất `V10..V13` + Excel + sự kiện thông báo, Web GĐ2 `BM-021b` + gỡ mock + UI/Noel E2E, Chatbot Web + Luật Nhà ở `BM-023b`, Hardening PR #25 (`458/458` test PASS), Production Deploy `BM-020` (PR #23) → PR #12–#27 | [sprint-04.md](sprints/sprint-04.md) |
| **5 - Reporting Backend, Vận hành & Nợ kỹ thuật** | Chưa chốt lịch | **Proposed** | Báo cáo tài chính và thống kê cư trú trực tiếp từ API nguồn `reporting/`, diễn tập backup/restore và đóng các lỗi nhỏ FE sau review | **3 Track song song đề xuất:** Backend `reporting/` (`BM-017`, `BM-018`), Hardening FE + nối báo cáo (`BM-021`), Diễn tập vận hành & bàn giao (`BM-019`, hoàn tất `BM-020`) | [sprint-05.md](sprints/sprint-05.md) |

## 3. Quy tắc điều chỉnh dự báo

- Sau mỗi Sprint Review, cập nhật roadmap theo Increment thực tế và kết quả kiểm chứng; không khai khống hạng mục chưa đạt DoD.
- Giữ ổn định Backlog ID; khi phát hiện trùng mã (như `BM-022` từng dùng cho cả Notification và Chatbot ở Sprint 3), chuẩn hóa mã mới (`BM-023`) và ghi vết minh bạch trong [backlog.md](backlog.md) và file Sprint liên quan.
- Phạm vi V2 ngoài kế hoạch hiện tại: điện/nước/internet, gửi email/SSE, thanh toán trực tuyến/đối soát tự động, refund/prepayment (xem [domain.md](domain.md#7-ngoài-v1)). *(Quản lý thẻ gửi xe `BM-024` đã được triển khai trên `main`.)*
