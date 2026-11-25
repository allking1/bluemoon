---
name: review-branch
description: Review một nhánh tính năng BlueMoon so với main và viết nhận xét gửi thành viên. Gọi bằng /review-branch, kèm tên nhánh và mã BM.
disable-model-invocation: true
arguments: [branch, bm]
allowed-tools: Bash(git log *), Bash(git diff *), Bash(git show *), Bash(git ls-tree *)
---

Review nhánh `origin/$branch` (backlog $bm) so với `origin/main`.
**Chỉ đọc và nhận xét.** Không sửa file trong repo, không checkout, không commit, không push.
Người dùng đã chạy `git fetch origin` trước khi gọi lệnh này.

## Bước 1 — Nắm phạm vi (rẻ, làm trước)

Chạy và đọc kết quả:

- `git log --oneline origin/main..origin/$branch`
- `git diff --stat origin/main...origin/$branch`
- `git ls-tree --name-only origin/main:src/main/resources/db/migration`
- `git ls-tree --name-only origin/$branch:src/main/resources/db/migration`

Báo lại ngắn: số commit, nhóm file thay đổi, migration mới. Nếu diff lớn (trên ~1.500 dòng), đề xuất chia review thành từng nhóm file và hỏi người dùng có muốn làm từng phần không.

## Bước 2 — Đọc tài liệu đúng phần

- `docs/backlog.md`: chỉ mục của $bm (bảng + acceptance).
- `docs/conventions.md`: toàn bộ (ngắn).
- `docs/domain.md`: chỉ các luật L-x và điểm O-x mà $bm nhắc tới.
- `docs/api/<module>.md` trên nhánh, nếu có: `git show origin/$branch:docs/api/<module>.md`.

## Bước 3 — Đọc code thay đổi

Đọc bằng `git show origin/$branch:<đường-dẫn>`. Thứ tự ưu tiên:
migration → entity → repository → service → security/config → controller → test → DTO.
Không đọc file không thay đổi, trừ khi cần để hiểu một lời gọi.

## Bước 4 — Kiểm tra theo danh sách

- **Transaction:** ghi DB rồi `throw RuntimeException` trong cùng `@Transactional` → bị rollback (ví dụ bộ đếm, audit, thu hồi token).
- **Thứ tự ghi:** đóng bản ghi cũ rồi insert bản mới khi có UNIQUE trên cột generated → phải `saveAndFlush` bản cũ trước (id dùng `IDENTITY` insert ngay).
- **Entity:** `@Version` khởi tạo khác null làm `save()` thành `merge()`; `equals/hashCode` không duyệt quan hệ.
- **Quyền:** API nghiệp vụ kiểm tra account ACTIVE + role qua hàm dùng chung; không tin id/role từ client; kiểm tra quyền trên đối tượng.
- **Phân tầng (AGENTS.md):** service không phụ thuộc HTTP; SQL/JPQL chỉ trong repository; controller không mapping.
- **Ranh giới module (AGENTS.md mục 7):** chỉ import tầng thấp hơn và chỉ qua `shared`, `security.CurrentAccount`, `<module>.api`; không import `entity`/`repository`/`dto`/`service` nội bộ của module khác; không thêm handler/quyền/`PageResponse` riêng; nhánh có sửa file của người khác hoặc file dùng chung thì ghi rõ người sở hữu đã đồng ý chưa (`docs/conventions.md` mục 8–9).
- **API:** lỗi qua exception chung, khóa `code`, tiếng Anh; danh sách dùng `PageResponse`; status đúng nghĩa.
- **Migration:** số không trùng với `main`; tên file và comment đầu file khớp; cột mới trên bảng có dữ liệu thì cho NULL; không sửa migration đã merge.
- **Test:** chạy trên MySQL với Flyway; đủ trường hợp thành công, 400, 401/403, 409, ngày biên; test mock không được dùng để chứng minh hành vi DB.
- **Bảo mật:** không có secret mặc định trong code/yaml; không log hay trả password, token, CCCD ngoài thiết kế.
- **Tài liệu:** backlog không ghi Done trước khi merge; mô tả khớp với code; quyết định mới ghi vào `docs/domain.md`.

## Bước 5 — Viết kết quả

Ghi vào `.review/$branch-<yyyy-mm-dd>.md` (thay `/` trong tên nhánh bằng `-`). Viết tiếng Việt, giọng trung lập, gửi được thẳng cho người làm nhánh:

1. **Tóm tắt:** nhánh làm được gì, có nên merge chưa, 3 việc quan trọng nhất.
2. **Điểm tốt** (ngắn).
3. **Lỗi**, mỗi lỗi một mục: mã (`I-1`, `P-1`…), mức độ (Chặn merge / Nên sửa / Góp ý), `file:dòng`, vấn đề, cách sửa, và nhãn:
   - **[Chắc chắn]**: thấy trực tiếp trong code;
   - **[Suy ra]**: suy luận từ cơ chế framework, người làm cần chạy để xác nhận.
4. **Đối chiếu acceptance của $bm:** bảng tiêu chí / hiện trạng / ✅ ⚠️ ❌.
5. **Chức năng còn thiếu** trong phạm vi $bm.
6. **Câu hỏi** cho người dùng nếu có điểm chưa rõ.

**Không bịa:** mọi khẳng định đều kèm `file:dòng` hoặc tên tài liệu. Không chắc thì ghi [Suy ra] hoặc đưa vào mục câu hỏi. Không ghi là test đã chạy nếu chưa chạy.
