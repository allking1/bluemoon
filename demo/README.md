# BlueMoon Demo LAN (Docker Compose + Dữ liệu mẫu)

Gói chạy demo BlueMoon trọn bộ trên mạng nội bộ (LAN) bằng **1 lệnh `docker compose up -d --build`**: tự sinh secret ngẫu nhiên, dựng MySQL + Backend + Frontend/Nginx và tự nạp dữ liệu mẫu chuẩn nghiệp vụ qua REST API thật.

> **Tách biệt hoàn toàn với `deploy/`:** thư mục `demo/` chỉ phục vụ trình diễn/nghiệm thu nội bộ qua HTTP LAN và **không dùng cho môi trường production**. Triển khai thật (HTTPS/TLS, backup/restore, chính sách secret production) xem tại [deploy/README.md](../deploy/README.md).

## 1. Yêu cầu

- Docker Desktop (Windows/macOS) hoặc Docker Engine + Docker Compose v2 (Linux).
- Không cần cài Java, Maven, Node hay MySQL trên máy chạy demo.

## 2. Chạy nhanh

```bash
cd demo
docker compose up -d --build
docker compose logs -f seed
```

Chờ `seed` chạy xong (lần đầu cần build image backend + frontend, sau đó nạp dữ liệu khoảng 15–30 giây). Cuối log `seed` sẽ in **bảng tài khoản** và **mật khẩu demo ngẫu nhiên** được sinh cho riêng lần chạy đó.

> Không cần tạo file `.env` — cấu hình mặc định chạy được ngay. Nếu muốn tùy chỉnh cổng, IP bind hoặc mật khẩu demo, sao chép `.env.example` thành `.env` (file `.env` không được commit).

## 3. Mở ứng dụng

- **Trên máy đang chạy Docker:** `http://localhost` (hoặc `http://localhost:<WEB_PORT>` nếu đổi cổng).
- **Trên máy khác trong cùng LAN (điện thoại, laptop giảng viên/người chấm):** `http://<IP LAN>` (hoặc `http://<IP LAN>:<WEB_PORT>`).
  - Xem IP LAN trên Windows: `ipconfig` (dòng `IPv4 Address` của Wi-Fi / Ethernet).
  - Xem IP LAN trên Linux: `ip -4 addr` hoặc `hostname -I`.
  - Xem IP LAN trên macOS: `ipconfig getifaddr en0`.

## 4. Lưu ý bảo mật & dữ liệu mẫu

- **Chỉ dùng trên mạng LAN tin cậy:** demo chạy qua **HTTP không mã hóa** (không TLS) để máy LAN mở thẳng bằng IP mà không gặp cảnh báo chứng chỉ tự ký.
- **Không nhập mật khẩu thật hoặc dữ liệu thật:** mọi tài khoản, CCCD (`099...`), số điện thoại (`0900...`), email (`@bluemoon.demo`), diện tích và **đơn giá phí** trong bộ seed đều là **dữ liệu giả minh họa** (ví dụ: Phí quản lý 7.000→7.500 đ/m² căn hộ, 10.000→11.000 đ/m² ki-ốt, 9.000→10.000 đ/m² penthouse; Phí vệ sinh 60.000 đ/căn; Phí gửi xe máy 70.000 đ/xe, ô tô 1.200.000 đ/xe).
- **Không dùng cho môi trường thật:** production phải dùng [deploy/](../deploy/README.md).
- **Chỉ demo trên máy cá nhân (không mở ra LAN):** đặt `WEB_BIND=127.0.0.1` trong `demo/.env` rồi chạy lại `docker compose up -d`.
- **Chỉ có container `frontend` (Nginx) mở cổng ra host:** MySQL và backend nằm trên network nội bộ Docker; Nginx chặn `/swagger-ui` và `/v3/api-docs` (trả `404`), tắt `server_tokens` và thêm các header `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`.
- **Bật AI Chatbot (`GEMINI_API_KEY`):** mặc định để trống (chatbot báo chưa cấu hình, các chức năng khác hoạt động bình thường). Nếu điền `GEMINI_API_KEY` trong `demo/.env`, cần lưu ý **chi phí / quota API** vì mọi máy truy cập được demo trong LAN đều có thể gửi câu hỏi tới chatbot dùng key của bạn.
- **Đổi `DEMO_PASSWORD` sau khi đã seed:** mật khẩu demo được ghi nhận khi seed lần đầu. Nếu sửa `DEMO_PASSWORD` trong `.env` sau khi DB đã có dữ liệu, mật khẩu của các tài khoản cũ **sẽ không tự đổi** — cần chạy `docker compose down -v && docker compose up -d` để tạo lại dữ liệu với mật khẩu mới.

## 5. Vận hành hằng ngày

| Tác vụ | Lệnh (chạy trong thư mục `demo/`) | Ghi chú |
|---|---|---|
| Xem lại bảng tài khoản & mật khẩu | `docker compose logs seed` | Không chứa token hay mật khẩu DB |
| Cập nhật sau khi kéo code mới | `docker compose up -d --build` | Giữ nguyên dữ liệu DB; `seed` thấy dữ liệu sẵn sẽ in lại bảng tài khoản và thoát 0 |
| Dừng demo (giữ dữ liệu) | `docker compose down` | Dữ liệu DB và secret vẫn nằm trong volume |
| Làm lại từ đầu (dữ liệu sạch + mật khẩu mới) | `docker compose down -v && docker compose up -d` | Xóa volume DB và secret; sinh bộ secret + mật khẩu demo mới |
| Kiểm tra trạng thái container | `docker compose ps -a` | `secrets` và `seed` phải `Exited (0)`; `db`, `backend`, `frontend` ở trạng thái `Up` |

## 6. Xử lý sự cố

- **Cổng 80 đang bận (IIS, Apache, Nginx, Skype...):**
  Tạo `demo/.env` (hoặc truyền biến môi trường) với:
  ```env
  WEB_PORT=8088
  ```
  rồi chạy `docker compose up -d` và mở `http://localhost:8088` hoặc `http://<IP LAN>:8088`.
- **Máy khác trong LAN không truy cập được (Windows Firewall chặn):**
  Mở PowerShell với quyền Administrator và tạo rule **chỉ cho phép mạng Private trong cùng LocalSubnet** (thay `80` bằng `WEB_PORT` nếu đổi cổng):
  ```powershell
  New-NetFirewallRule -DisplayName "BlueMoon Demo LAN" -Direction Inbound -Protocol TCP -LocalPort 80 -Profile Private -RemoteAddress LocalSubnet -Action Allow
  ```
  Sau khi demo xong có thể gỡ rule:
  ```powershell
  Remove-NetFirewallRule -DisplayName "BlueMoon Demo LAN"
  ```
- **Container `seed` thoát lỗi (exit != 0):**
  1. Xem chi tiết lỗi (có method, path, status, mã lỗi nghiệp vụ): `docker compose logs seed`.
  2. Nếu lỗi giữa chừng (DB bị seed dở dang), xóa sạch volume và chạy lại:
     ```bash
     docker compose down -v
     docker compose up -d
     docker compose logs -f seed
     ```

## 7. Kịch bản demo gợi ý theo vai trò

Mốc thời gian dữ liệu tự động tính tương đối theo tháng hiện tại (`M0`, múi giờ `Asia/Ho_Chi_Minh`, dữ liệu trải từ `M-5` tới `M0`).

| Tài khoản | Vai trò | Kịch bản trình diễn gợi ý |
|---|---|---|
| `admin` | `ADMIN` | Vào hàng chờ xác minh để thấy 2 đơn `PENDING` (`cudan.cho1`, `cudan.cho2`) và 1 đơn `REJECTED` (`cudan.tuchoi`); duyệt 1 đơn `PENDING` trực tiếp khi demo; xem quản trị tài khoản & phân quyền. |
| `manager` | `MANAGER` | Xem 30 căn (3 ki-ốt tầng 1, 24 căn hộ tầng 2–7, 2 penthouse tầng 8, 1 căn `A-0803` đang `DRAFT`); kiểm tra đồng sở hữu (`A-0202` 50/50, `A-0203` tỷ lệ `null`), chuyển nhượng `A-0201` đầu kỳ `M-3`, thuê trực tiếp từ chung cư (`BUILDING_TENANT` tại `A-0301`, `K-0103`), 20 hộ/cư trú (thuê lại `A-0204`, đổi chủ hộ, chuyển căn, đóng hộ), bảng giá phí (Phí quản lý tăng từ `M-2`), đợt đóng góp (`CLOSED` / `OPEN` / `DEMO-DRAFT`) và thông báo (toàn chung cư, theo tầng, nháp). |
| `accountant` | `ACCOUNTANT` | Xem hóa đơn kỳ `M0` đang ở trạng thái `DRAFT` (kể cả hóa đơn lập tay `EXTERNAL_AMOUNT` ở `A-0202` và dòng phí gửi xe), **phát hành hóa đơn M0**, **ghi thu trực tiếp trên trình duyệt qua IP LAN** (kiểm chứng `Idempotency-Key` hoạt động ở HTTP LAN), xem hóa đơn `M-1` bị hủy + bản thay thế, xem chứng từ `VOID` có lý do và chứng từ nộp gộp phí + đóng góp, kiểm tra báo cáo / xuất Excel. |
| `cudan.an` | `USER` (chủ mới `A-0201`) | Chỉ xem được hóa đơn của `A-0201` từ kỳ `M-3` trở đi sau ngày chuyển nhượng (`L-07`), xem thông báo và tải phiếu báo phí Excel. |
| `cudan.cu` | `USER` (chủ cũ `A-0201`) | Vẫn xem được hóa đơn lịch sử `M-5`, `M-4` trước ngày chuyển nhượng, **không** thấy hóa đơn từ `M-3` trở đi (`L-07`). |
| `cudan.binh` | `USER` (đồng sở hữu `A-0202`) | Đại diện chịu phí cho căn đồng sở hữu 50/50, xem hóa đơn và lịch sử thông báo. |
| `cudan.dung` | `USER` (chủ căn cho thuê `A-0204`) | Căn có hộ thuê cư trú nhưng chủ sở hữu vẫn là người chịu phí (`L-03`). |
| `cudan.em` | `USER` (thuê ki-ốt `K-0103`) | Hợp đồng `BUILDING_TENANT` thuê trực tiếp từ chung cư, nhận hóa đơn ki-ốt. |
| `cudan.cho1` | `PENDING_VERIFICATION` | Xem trạng thái chờ duyệt xác minh; kiểm chứng các API nghiệp vụ bị chặn (`403`) cho tới khi `admin` phê duyệt. |
