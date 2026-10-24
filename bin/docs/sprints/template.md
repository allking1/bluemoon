# Mẫu kế hoạch Sprint NN - Tên ngắn

Sao chép mẫu thành `sprint-NN.md` khi chuẩn bị sprint. Không tạo trước hàng loạt file như thể nhóm đã cam kết. Các trường "chưa" giữ nguyên đến khi có thông tin thật.

## 1. Thông tin

- Trạng thái kế hoạch: Proposed / Planned / Active / Closed / Cancelled.
- Ngày bắt đầu/kết thúc và cadence: chưa xác định.
- Product Owner / Scrum Master / Developers: chưa phân công.
- Capacity, ngày vắng và phụ thuộc môi trường: chưa có.
- Nguồn trạng thái item: [backlog.md](../backlog.md).

## 2. Sprint Goal

Một mục tiêu diễn đạt giá trị hoặc hành vi người dùng đạt được, gắn Product Goal. Không chỉ liệt kê controller/entity cần tạo.

## 3. Phạm vi được chọn trong Planning

| Backlog ID | Hành vi/kết quả | Acceptance / phụ thuộc | Ước lượng nhóm | Owner |
|---|---|---|---|---|
| Chưa chọn | Chưa xác định | Liên kết item và quyết định | Chưa ước lượng | Chưa nhận |

Nêu phần ngoài phạm vi và các điểm còn chặn. Không tạo một bảng trạng thái công việc thứ hai ở đây.

## 4. Kế hoạch thực hiện

Các task đủ nhỏ, thứ tự phụ thuộc, việc code/test/migration/security/tài liệu và cách phối hợp. Developers cập nhật khi học được thông tin mới mà vẫn giữ Goal.

## 5. Acceptance và demo

- Dữ liệu giả/điều kiện chuẩn bị.
- Kịch bản người dùng xuyên qua API, gồm thành công và lỗi/quyền quan trọng.
- Kết quả mong đợi có thể kiểm tra, không chỉ "API chạy tốt".

## 6. Kiểm chứng và DoD

Test/lệnh cần chạy theo rủi ro; report và môi trường cần có. Áp dụng [DoD](../testing.md#4-definition-of-done-của-increment); không viết lại một DoD yếu hơn cho sprint này.

## 7. Theo dõi thay đổi phạm vi

Ghi quyết định quan trọng: thay đổi gì, lý do, tác động Goal và item được thêm/bỏ. Việc mới vào backlog; phạm vi sprint điều chỉnh qua trao đổi của nhóm.

## 8. Sprint Review

- Goal đạt/chưa đạt và bằng chứng.
- Increment Done, link item/PR/test; phần chưa đạt DoD phải được nói rõ.
- Phản hồi stakeholder và item mới/thay đổi thứ tự backlog.
- Ảnh hưởng dự báo sprint tiếp theo, không tự gia hạn sprint.

## 9. Sprint Retrospective

| Điều cần cải thiện | Hành động cụ thể | Người chịu trách nhiệm | Thời điểm xem lại |
|---|---|---|---|
| Chưa thảo luận | Chưa chọn | Chưa phân công | Chưa đặt |

## 10. Bàn giao sang sprint sau

Quyết định, bài học và cản trở còn hiệu lực; link item chưa xong được đưa lại backlog. Không dùng phần này để ngầm chuyển toàn bộ việc sang sprint kế tiếp mà không Planning.
