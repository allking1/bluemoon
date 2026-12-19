# Cách làm việc Agile/Scrum của BlueMoon

**Trạng thái:** Đang vận hành (cập nhật 2026-12-19 theo kết quả Sprint 1–4). Cadence chuẩn đề xuất 2 tuần/sprint; các sprint chạy nối tiếp trên `main`, bên trong chia nhiều track song song theo ranh giới module `.api`.

## 1. Cam kết vận hành

- Product Goal và phạm vi: [domain.md](domain.md).
- Danh sách việc và trạng thái duy nhất: [Product Backlog](backlog.md).
- Dự báo thứ tự: [roadmap.md](roadmap.md), không phải cam kết toàn bộ phạm vi/ngày giao.
- Sprint Goal, phạm vi được chọn và kế hoạch thực hiện: file trong `docs/sprints/`.
- Chất lượng Increment: [Definition of Done](testing.md#4-definition-of-done-của-increment).

Mỗi sprint tạo một Increment dùng được qua API. Thiết kế, code, test, security và tài liệu cùng được thực hiện cho lát cắt được chọn; không chia sprint theo các pha "thiết kế toàn bộ -> code toàn bộ -> test cuối".

## 2. Vai trò và người đảm nhiệm

| Trách nhiệm | Việc nhóm cần làm | Người đảm nhiệm hiện tại |
|---|---|---|
| Product Owner / Scrum Master | Chốt mục tiêu/ưu tiên, làm rõ rule, điều phối tích hợp, review & merge PR vào `main` | Hồ Sỹ Toàn (`allking1`) |
| Developers (Backend) | Refine/ước lượng, thiết kế contract `.api`, code, migration, test MySQL, tài liệu API | `Le Quang Phuc` (`shared`/`security`/`identity`/`notification`), `thanhnguyen4079` (`property`/`billing`/`collection`), `hunganh` (`residency`/`contribution`), `Ha Tien Khiem` (`chatbot`) |
| Developers (Frontend & Ops) | Xây dựng giao diện Web (`frontend/`), cấu hình Docker Compose/Nginx triển khai (`deploy/`) | `NhatMinh0311` (`frontend`, `deploy`), phối hợp UI/Widget với `Ha Tien Khiem` và `thanhnguyen4079` |
| Stakeholder/người dùng nghiệp vụ | Đối chiếu kịch bản trong Sprint Review, phản hồi kết quả và nhu cầu | Ban giảng huấn / đại diện đánh giá môn học |

Một nhóm nhỏ có thể kiêm nhiệm phù hợp nhưng vẫn giữ rõ trách nhiệm. AI hỗ trợ phân tích, code, tài liệu và kiểm chứng; không tự nhận vai trò PO, tự chốt nghiệp vụ hoặc tạo bằng chứng review của con người.

## 3. Nhịp sprint đề xuất

Đề xuất sprint dài **hai tuần**, giữ cố định khi nhóm đã chọn; chưa gán ngày lịch hoặc ngụ ý nhóm đã bắt đầu Sprint 1. Trong Scrum, sprint có độ dài cố định tối đa một tháng. Nguồn framework: [Scrum Guide](https://scrumguides.org/scrum-guide.html).

Timebox dưới đây là **thỏa thuận đề xuất của BlueMoon cho sprint hai tuần**, không phải thời lượng bắt buộc do Scrum Guide quy định:

| Hoạt động | Nhịp / timebox đề xuất | Kết quả cần lưu |
|---|---|---|
| Sprint Planning | Đầu sprint, khoảng 2 giờ; điều chỉnh theo nhóm | Một Sprint Goal, các item được chọn và kế hoạch thực hiện |
| Daily Scrum | 15 phút mỗi ngày làm việc | Kế hoạch ngày điều chỉnh theo Goal và cản trở cần xử lý |
| Backlog refinement | Khoảng 30-60 phút, 1-2 lần/tuần theo nhu cầu | Làm rõ/chia nhỏ/ước lượng item sắp tới; không tự coi là sự kiện Scrum chính thức |
| Sprint Review | Cuối sprint, khoảng 1 giờ | Kiểm tra Increment với stakeholder, phản hồi và thay đổi backlog |
| Sprint Retrospective | Sau Review, khoảng 45 phút | Một vài hành động cải thiện có người chịu trách nhiệm và thời điểm xem lại |

Review là buổi cùng kiểm tra sản phẩm, không chỉ báo cáo slide hoặc xin một chữ ký cho xong. Retrospective xem cách làm việc, không thay cho review nghiệp vụ. Sprint tiếp theo được lập kế hoạch dựa trên điều đã học.

## 4. Sẵn sàng đưa item vào Planning

Checklist readiness sau là **quy ước nhóm**, không phải artifact/commitment bắt buộc riêng của Scrum:

- Có đối tượng sử dụng, mục đích và phạm vi rõ.
- Acceptance criteria có thể kiểm chứng, bao gồm lỗi/quyền liên quan.
- Các câu hỏi quyết định hành vi của item đã có đáp án; phụ thuộc đã rõ hoặc có cách xử lý.
- Item đủ nhỏ để có khả năng hoàn thành trong một sprint; item quá lớn phải tách theo hành vi có giá trị.
- Developers ước lượng bằng phương pháp nhóm thống nhất và xem capacity thực tế.

Không tự điền story point, velocity, tên người hoặc ngày hoàn thành cho đủ bảng. Story point là lựa chọn của nhóm, không phải yêu cầu bắt buộc. Khi chưa có lịch sử, dùng dự báo thận trọng và điều chỉnh sau Review.

## 5. Sprint Planning

1. PO nêu nhu cầu ưu tiên và giá trị; nhóm xây một Sprint Goal có thể diễn đạt bằng kết quả người dùng.
2. Developers xét ngày làm việc, nghỉ/vắng, năng lực, phụ thuộc và chất lượng cần đạt; tự chọn lượng việc phù hợp từ backlog.
3. Refine acceptance, chốt các quyết định còn chặn và tách việc lớn.
4. Lập kế hoạch kỹ thuật đủ để bắt đầu, gồm cả migration, test, security và tài liệu của story.
5. Ghi kế hoạch trong file sprint. Roadmap là đầu vào tham khảo, không tự điền toàn bộ item dự báo thành cam kết.

Sprint Goal là định hướng chung; tập item và kế hoạch có thể điều chỉnh qua trao đổi khi có thông tin mới, miễn không làm mất Goal hoặc giảm chất lượng.

## 6. Theo dõi công việc

| Trạng thái nhóm | Ý nghĩa |
|---|---|
| Draft | Ý tưởng/item đang refine, còn điểm chưa đủ rõ |
| Ready | Đã làm rõ đủ để cân nhắc tại Planning |
| In Progress | Đã bắt đầu thực hiện trong phạm vi được giao |
| In Review | Chờ review/kiểm chứng còn lại |
| Blocked | Cản trở cụ thể, có mô tả và người/việc cần gỡ |
| Done | Đạt acceptance và DoD, có bằng chứng |

Trạng thái chính lưu ở `backlog.md`; nếu dùng issue board về sau, chuyển nguồn trạng thái sang board và cập nhật quy ước, không duy trì hai bảng lệch nhau. File sprint chỉ dẫn ID và lưu Goal/kế hoạch/kết quả/feedback.

Khi dùng backlog Markdown, trạng thái trên nhánh PR phản ánh công việc của nhánh; Done được xác nhận trên `main` sau merge theo CONTRIBUTING. Không coi nhánh chưa merge là Increment đã bàn giao.

Khuyến nghị ban đầu mỗi người chỉ có một item đang triển khai; giới hạn WIP có thể refine. Không dùng số commit, LOC hoặc velocity để xếp hạng cá nhân.

## 7. Thay đổi và kết thúc sprint

- Yêu cầu mới vào Product Backlog, không tự chen vào sprint. Việc cần xử lý ngay phải trao đổi tác động với PO/Developers và điều chỉnh phạm vi minh bạch.
- Bug và rủi ro bảo mật được phân loại theo tác động thực; ưu tiên xử lý phù hợp, vẫn lưu bằng chứng và regression test.
- Nếu Goal không còn phù hợp, PO quyết định việc hủy sprint theo framework; AI không tự đổi Goal hoặc hủy sprint.
- Không kéo dài sprint vì thiếu việc. Item chưa đạt DoD quay về backlog để lập kế hoạch lại; nêu rõ phần đã có/chưa có nhưng không tính phần chưa Done là Increment.
- Review ghi kịch bản demo, bằng chứng, phản hồi và item mới. Retro chọn hành động cải thiện có thể theo dõi ở sprint tiếp theo.

## 8. Quy ước thực thi song song & trạng thái hiện tại

- Nhóm **không chạy 2 Sprint chồng chéo ngày** trên cùng nhánh `main`; thay vào đó, mỗi Sprint có một Sprint Goal chung và chia thành nhiều **Track song song** theo bảng phân quyền module ở [conventions.md mục 8](conventions.md#8-ai-được-sửa-file-nào).
- Trước khi hai track phụ thuộc nhau bắt đầu code song song, bên cung cấp phải chốt chữ ký trong `<module>.api` (và giữ sớm số migration Flyway nếu có đổi schema).
- Hiện nhóm đã hoàn tất Sprint 1–4 ([sprint-01.md](sprints/sprint-01.md) → [sprint-04.md](sprints/sprint-04.md)) và đề xuất [sprint-05.md](sprints/sprint-05.md) (`Proposed`) cho các hạng mục còn lại trong [backlog.md](backlog.md).
