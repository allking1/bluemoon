# Sprint 1 - Identity

**Trạng thái kế hoạch:** PROPOSED, chưa bắt đầu và chưa cam kết Sprint Backlog.

| Thuộc tính | Giá trị |
|---|---|
| Cadence | Đề xuất hai tuần; cần nhóm chốt |
| Ngày bắt đầu / kết thúc | Chưa xác định |
| Product Owner / Scrum Master / Developers | Chưa phân công |
| Capacity / ước lượng | Chưa có; không suy ra từ roadmap |
| Nguồn trạng thái item | [Product Backlog](../backlog.md) |

## 1. Sprint Goal dự kiến

Người dùng có account hợp lệ đăng nhập và truy cập được API được bảo vệ, có thể duy trì/kết thúc phiên theo policy token đã thống nhất.

Đây là hướng kế thừa yêu cầu Sprint 1 về access JWT + refresh token từ BlueMoon cũ, dùng làm đề xuất cho bản mới. Goal và phạm vi cuối cùng được chốt trong Planning.

## 2. Phạm vi ứng viên

| Item | Kết quả dự kiến | Điều kiện |
|---|---|---|
| BM-001 | Local/CI chạy được app, migration và test MySQL phục vụ Identity | Chọn MySQL, dependency, môi trường và bootstrap account |
| BM-002 | Login/access JWT và API bảo vệ hoạt động đúng quyền | O-01/O-02 |
| BM-003 | Refresh rotation, reuse và logout có hành vi xác định | O-02, contract token và transaction |
| BM-004 | Xem account hiện tại/đổi mật khẩu theo policy | O-01/O-02 |
| BM-005 | Tự đăng ký/duyệt | Chỉ chọn nếu PO muốn, capacity đủ và O-03/O-04 rõ |

BM-005 không phải phạm vi ngầm định. Nếu lượng việc quá lớn, nhóm tách/reorder item trong Planning nhưng vẫn phải có Increment dùng được và giữ chất lượng. Chưa triển khai Property/Residency/Billing chỉ để "chuẩn bị trước".

## 3. Quyết định cần refine trước code phụ thuộc

- Ma trận endpoint chi tiết trên bốn role ADMIN/MANAGER/ACCOUNTANT/USER của `domain.md`; cách cấp Person/account bootstrap không hardcode credential. Person thuộc Identity, không cần code Property/Residency để có hồ sơ chuẩn.
- Access JWT: thư viện/tích hợp, thuật toán/key, issuer/audience, claim, TTL và clock tolerance.
- Refresh: secret hay JWT, lưu trữ phía server, expiry, rotation, reuse detection, xử lý hai request cùng token.
- Truyền/lưu token ở client; CORS, CSRF, cookie nếu sử dụng, tách credential theo môi trường.
- Logout một phiên hay mọi phiên; khóa account, đổi password/role có vô hiệu access token ngay không và cơ chế hỗ trợ.
- Tự đăng ký/duyệt có nằm trong sprint không; liên kết Person và dữ liệu đối chiếu cần gì. Không chọn số bảng để thay quyết định này.
- DB version, profile, dependency migration/token/test và môi trường CI.

Đề xuất kỹ thuật ban đầu: access JWT, refresh secret ngẫu nhiên lưu hash và rotation. Đây chưa phải quyết định chốt; không tự ghi TTL hoặc số bảng như đã được duyệt.

## 4. Kế hoạch thực hiện sau Planning

1. Đối chiếu luật kế thừa trong `domain.md`, ghi quyết định còn thiếu và contract HTTP cho story được chọn tại `docs/api/identity.md` khi triển khai: request/response, lỗi, auth, status; chưa tạo contract hoặc endpoint giả trong đợt chuẩn bị.
2. Thiết lập môi trường/migration/test tối thiểu để triển khai lát cắt Identity; xác nhận test discovery và CI.
3. Xây account/role/password và login từ repository -> service -> controller, có kiểm tra auth thực.
4. Thêm refresh/logout/đổi mật khẩu theo policy và bảo vệ transaction, concurrency cần thiết.
5. Tự review, chạy bộ test, đối chiếu acceptance, cập nhật hướng dẫn và demo qua API client.

Test và tài liệu được viết cùng từng item, không đợi bước cuối mới bắt đầu. Các task cụ thể/owner/ước lượng sẽ do Developers điền khi có capacity.

## 5. Kịch bản demo Increment

Với fixture giả và account bootstrap an toàn:

1. Credential sai bị từ chối; account hợp lệ đăng nhập được.
2. Access token hợp lệ gọi được API thuộc quyền; không token, sai token hoặc sai quyền bị từ chối đúng hợp đồng.
3. Refresh token hợp lệ duy trì phiên; token cũ/revoked/expired và request đồng thời được xử lý đúng policy.
4. Logout kết thúc đúng phạm vi đã chốt; làm rõ access JWT còn hiệu lực hay bị thu hồi theo thiết kế.
5. Account hiện tại/đổi mật khẩu hoạt động đúng policy nếu BM-004 được chọn và đạt DoD.

Demo không thay unit/web/integration test và không dùng credential hay người thật.

## 6. Kiểm chứng dự kiến

- Unit test: credential/state/token policy và trường hợp lỗi.
- HTTP/security test: DTO/validation, 401/403, endpoint bảo vệ và payload không lộ secret.
- MySQL integration test: migration, constraint, refresh rotation/rollback và concurrency quan trọng.
- `verify` và CI: đọc report để xác nhận đúng test đã chạy; thiết lập lệnh thật trong BM-001.
- Đối chiếu [Definition of Done](../testing.md#4-definition-of-done-của-increment) cho từng item.

Chưa có test report, PR hoặc Increment trong bản tài liệu này.

## 7. Sprint Review - chưa diễn ra

Khi Review, ghi Goal đạt/chưa đạt và bằng chứng; item Done liên kết trạng thái backlog/PR/test; phần chưa xong và nguyên nhân; phản hồi stakeholder; điều chỉnh Product Backlog/roadmap. Chưa điền kết quả giả.

## 8. Retrospective - chưa diễn ra

Khi Retro, ghi điều hiệu quả, trở ngại, hành động cải thiện cụ thể, người chịu trách nhiệm và thời điểm kiểm tra lại ở sprint tiếp theo.
