# QUY TRÌNH LÀM MỘT CHỨC NĂNG

**Một chức năng -> một người phụ trách -> một nhánh -> một Pull Request.** Ví dụ xuyên suốt: `BM-002 - Đăng nhập JWT`. Chức năng lớn phải chia nhỏ trước khi nhận; quy trình Git dưới đây áp dụng khi repo đã có `origin` và `main`.

> **Giai đoạn tích hợp (từ 14/11/2026 đến khi nhánh `residency` merge vào `main`):** tạo nhánh từ `origin/residency` thay vì `main`, mở PR vào `residency`, theo [docs/conventions.md mục 10](docs/conventions.md#10-giai-đoạn-tích-hợp-trên-nhánh-residency). Ranh giới file mỗi người được sửa: [docs/conventions.md mục 8–9](docs/conventions.md).

## 1. Nhận việc

Chọn item đã đủ rõ trong [backlog](docs/backlog.md) của sprint hiện tại và xác định người phụ trách. Đọc [AGENTS.md](AGENTS.md), đối chiếu luật và điểm mở trong `domain.md`, làm rõ input/output, quyền, acceptance criteria và phạm vi API/DB trước khi code. Repo chưa có Git/remote thì thiết lập bằng nhiệm vụ riêng, không chạy các lệnh bên dưới như thể đã có sẵn.

## 2. Tạo nhánh riêng

Kiểm tra working tree; nếu có thay đổi chưa xử lý, giữ lại và xử lý đúng công việc trước khi chuyển nhánh. Sau đó:

```bash
git status --short
git switch main
git pull --ff-only origin main
git switch -c feat/BM-002-login-jwt
```

Tên nhánh: `<type>/<backlog-id>-<mo-ta>`, ví dụ `feat/BM-002-login-jwt`, `fix/BM-003-refresh-token`. Trên nhánh vừa tạo, cập nhật người phụ trách và trạng thái `In Progress` trong backlog.

## 3. Triển khai chức năng

Ghi contract API -> xác định tác động DB -> entity và SQL migration -> repository -> service nghiệp vụ/mapping DTO -> controller trả `ResponseEntity<DTO>`. Viết test cùng chức năng, cập nhật tài liệu liên quan; không mở rộng CRUD/module ngoài acceptance.

**Có đổi schema/dữ liệu danh mục bắt buộc:** thêm `V<version>__<description>.sql` trong `src/main/resources/db/migration/`, cùng PR với code; không sửa migration đã merge/áp dụng DB dùng chung. **Không đổi DB:** không tạo SQL cho có; ghi lý do trong PR. Xem [quy tắc migration](docs/architecture.md#4-persistence-và-database-migration).

## 4. Tự kiểm tra

Chạy test phù hợp và Maven `verify` khi môi trường đáp ứng; PowerShell dùng `./mvnw.cmd verify`, Linux/macOS dùng `./mvnw verify`. Đối chiếu acceptance và [DoD](docs/testing.md), đọc diff, kiểm tra cả file mới và chạy `git diff --check`. Nếu kiểm tra bắt buộc bị chặn, nêu lý do, chưa đánh dấu Done.

Nếu có migration: thử trên MySQL từ DB trống và từ version trước có dữ liệu (nếu có), kiểm tra dữ liệu được giữ/chuyển đúng và JPA mapping hợp lệ. Không coi test với schema Hibernate tự tạo là bằng chứng migration chạy được.

## 5. Commit và push nhánh

Chỉ `git add` các file của chức năng, sau đó kiểm tra nội dung đã stage:

```bash
git diff --cached
git commit -m "feat(identity): add JWT login"
git push -u origin feat/BM-002-login-jwt
```

Commit theo `<type>(<module>): <thay-doi-ro-rang>`; type thường dùng: `feat`, `fix`, `test`, `refactor`, `docs`. Một chức năng có thể có nhiều commit có ý nghĩa; tránh message chỉ ghi `fix` hoặc `update`. Không commit secret, dữ liệu thật hoặc build output.

## 6. Tạo PR và xử lý review

Tạo PR từ nhánh chức năng vào `main`, chuyển item sang `In Review`. Nội dung PR gồm: **backlog ID/sprint, chức năng đã làm, API thay đổi, DB có/không thay đổi (migration version và tác động dữ liệu nếu có), lệnh test và kết quả, phần còn thiếu**.

Nhờ một thành viên khác review; sửa trên cùng nhánh, test lại và push tiếp vào PR đó. Nếu `main` thay đổi, cập nhật nhánh bằng `git fetch origin` rồi `git merge origin/main`, xử lý conflict và chạy lại kiểm tra liên quan. Kiểm tra thứ tự/trùng version migration; chỉ đổi version bản nháp chưa merge/chưa dùng chung và kiểm thử lại trên DB test mới. Nếu làm một mình, tự review diff và ghi rõ không có review độc lập.

## 7. Merge và hoàn tất

Khi acceptance/DoD đạt, đưa link PR/bằng chứng và trạng thái `Done` dự kiến vào backlog trên nhánh chức năng, cùng PR. Chỉ xác nhận Done trên `main` sau merge. Người có quyền dùng **Create a merge commit** khi review và CI bắt buộc của bản cuối đã đạt. Nếu CI chưa thiết lập, ghi bằng chứng kiểm tra thủ công và giới hạn; không nói CI đã chạy.

Sau merge: kiểm tra backlog trên `main` đã phản ánh kết quả, xóa nhánh chức năng đã xong trên remote và cập nhật local `main` bằng `git switch main`, `git pull --ff-only origin main`. Dùng kết quả trong Sprint Review.

Không push trực tiếp vào `main`, không force-push hoặc ghi đè việc người khác. Khi nhờ AI hỗ trợ, quyền commit/push/merge phải nằm trong công việc đã giao; AI không tự đánh dấu review hoặc kiểm thử thành công.
