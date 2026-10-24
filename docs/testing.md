# Chiến lược kiểm thử và Definition of Done

Baseline v0.2. Hiện trạng code/test ở [README](../README.md#2-hiện-trạng-có-thể-kiểm-tra); tài liệu này xác định kiểm chứng khi triển khai, không phải báo cáo đã chạy.

## 1. Chọn test theo hành vi và rủi ro

| Loại | Mục tiêu | Ví dụ |
|---|---|---|
| Unit | Rule/use case có thể kiểm tra độc lập | Sai trạng thái account, rule tính tiền, khoảng hiệu lực |
| Web/controller + security | Binding, validation, status, DTO và quyền tại HTTP boundary | Input sai -> lỗi hợp đồng; thiếu auth -> 401; không đủ quyền -> 403 |
| Repository/MySQL | Mapping, query, constraint, lock, phân trang | UNIQUE trùng, truy vấn theo ngày, fetch plan cần thiết |
| Integration/use case | Nhiều thành phần cùng hoạt động và rollback đúng | Ghi thu không tạo biên nhận khi bước ghi thất bại |
| Contract/acceptance | Hành vi người dùng trong backlog đạt được | Đăng nhập -> gọi API bảo vệ -> refresh -> logout |

Không dùng full application context cho mọi unit test. Không mock JPA rồi kết luận SQL/locking đã đúng. Test rủi ro phụ thuộc MySQL bằng MySQL; nếu dùng H2 cho test nhanh, nêu giới hạn, không coi là thay thế kiểm chứng MySQL.

## 2. Công cụ và discovery

- Dùng JUnit Jupiter và công cụ test phù hợp dependency thực tế. Chưa giả định đã có Mockito, Testcontainers, Failsafe, coverage hoặc architecture-test plugin nếu chưa kiểm tra `pom.xml`.
- Hướng triển khai integration test: Testcontainers MySQL, DB cô lập và Flyway thật. Chốt MySQL version cùng môi trường dự kiến.
- Với SQL migration, kiểm tra hai đường: dựng DB từ trống và nâng cấp từ version trước có dữ liệu giả đại diện nếu đã có version trước. Xác nhận dữ liệu được giữ/chuyển đúng, constraint/index và JPA mapping hợp lệ; chạy migrate lại không phát sinh thay đổi. Schema Hibernate tự tạo không thay thế bằng chứng này.
- Trước khi cấu hình Failsafe, dùng tên kết thúc `Test`, ví dụ `UserAccountRepositoryIntegrationTest`, để phù hợp discovery Surefire mặc định. File `*IT` không được coi là đã chạy chỉ vì `mvn verify` thành công.
- Nếu chọn `*IT` về sau, cấu hình Failsafe và xác nhận số test trong report. Ghi lệnh riêng nếu test/tag/profile cần tham số.
- Test không phụ thuộc thứ tự, dữ liệu thật, mạng ngoài hoặc đồng hồ máy. Inject `Clock`/fixed time cho hành vi thời gian; cô lập DB và fixture.

## 3. Bộ kiểm tra quan trọng theo module

| Module | Hành vi cần bao phủ khi triển khai |
|---|---|
| Identity | Sai credential, token hết hạn/không hợp lệ, pending/khóa/đổi quyền, refresh rotation/reuse, logout; đổi ID không đọc được account/Person/invoice ngoài quyền |
| Property | Tài sản không tồn tại, diện tích cố định sau ACTIVE, sở hữu/đại diện/BUILDING_TENANT, hiệu lực/chuyển nhượng; không suy tenant từ việc thiếu ownership |
| Residency | Thành viên/hộ/nơi ở, ngày biên, overlap và thay đổi trạng thái theo policy |
| Billing | Đơn giá/đầu vào thiếu, HALF_UP/ngày 01, retry và snapshot; chặn sửa tiền sau phát hành hoặc hủy invoice có thu hợp lệ; USER xem theo billed person |
| Collection | Thu nhiều lần/không vượt nợ, tổng receipt bằng payment, retry/concurrent update, VOID có actor/time/reason và rollback; không cộng tiền hai lần |
| Contribution | Đúng đợt/đối tượng; không sinh nợ bắt buộc; không tính trùng tiền |
| Reporting | Đối chiếu nguồn, trạng thái hủy, phân biệt kỳ phí/ngày thực nhận/ngày nhập, phân quyền và tập dữ liệu rỗng |

Chỉ viết test cho hành vi đã xác định. Một câu hỏi nghiệp vụ chưa có đáp án cần được refine, không tự biến giả định trong test thành quyết định sản phẩm.

## 4. Definition of Done của Increment

Một backlog item sản phẩm chỉ được tính Done khi:

- Acceptance criteria đã thống nhất được thực hiện và có bằng chứng kiểm chứng.
- Code tuân thủ tầng/module và các quy tắc liên quan trong `AGENTS.md`.
- Input, lỗi và quyền được xử lý; với dữ liệu theo người/tài sản có kiểm tra quyền đối tượng.
- Có test phù hợp cho hành vi thành công, thất bại và biên quan trọng; thêm regression test khi sửa bug có thể tái hiện.
- Build/test bắt buộc của thay đổi chạy thành công trong môi trường đáp ứng; đọc report để biết test thực sự đã chạy.
- Schema/dữ liệu danh mục bắt buộc thay đổi có SQL migration cùng PR với code; version hợp lệ, kiểm tra MySQL từ trống và nâng cấp có dữ liệu nếu có version trước. Không đổi DB thì PR ghi lý do không cần migration.
- API/cách chạy/nghiệp vụ thay đổi được cập nhật tại tài liệu sở hữu tương ứng.
- Diff đã được review theo quy trình nhóm; không có secret, dữ liệu thật hoặc bỏ kiểm tra để làm xanh.
- Increment tích hợp với phần trước, dùng được qua API và có kịch bản demo; không chỉ là các lớp chưa nối thành hành vi.

DoD là điều kiện chất lượng chung; acceptance criteria là hành vi cụ thể của từng story. PO/stakeholder phản hồi sản phẩm, không được dùng việc "đã xem demo" để thay cho bằng chứng DoD.

## 5. Bằng chứng và công việc chưa hoàn thành

Gắn vào PR/sprint review: backlog ID, commit/PR khi có, lệnh đã chạy, kết quả/số test từ report, tiêu chí đã kiểm chứng và giới hạn môi trường. Không ghi số test, coverage hoặc hiệu năng từ trí nhớ.

Backlog trong nhánh PR có thể ghi Done dự kiến khi đủ DoD; nguồn kết quả đã tích hợp là `backlog.md` trên `main` sau merge, không dùng nhánh chưa merge để tuyên bố sprint đã bàn giao.

Test bắt buộc bị chặn -> trạng thái Blocked hoặc còn In Progress, nêu nguyên nhân. Các kiểm tra không liên quan có thể đánh dấu N/A kèm lý do; không dùng N/A để bỏ tiêu chí quan trọng.

Story chưa đạt DoD cuối sprint không tính Done, không nhận phần trăm "gần xong" như Increment. Trình bày trạng thái minh bạch trong trao đổi Review, đưa phần chưa xong về Product Backlog và lập kế hoạch lại; không kéo dài sprint để hoàn tất.

## 6. Kiểm chứng cho thay đổi chỉ có tài liệu

Đọc nội dung, kiểm tra link nội bộ, tính nhất quán giữa rules/architecture/backlog/sprint và xác nhận chỉ các file được giao thay đổi. Không yêu cầu Maven test cho sửa Markdown thuần túy. Hoàn thành bộ tài liệu không có nghĩa các story backend hoặc Sprint 1 đã Done.
