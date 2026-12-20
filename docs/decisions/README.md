# Nhật ký quyết định

Ghi quyết định có ảnh hưởng lâu dài đến nghiệp vụ, kiến trúc, API, schema hoặc cách vận hành. Không cần ADR cho đổi tên biến, sửa typo hoặc lựa chọn kỹ thuật cục bộ có thể giải thích trong PR.

## 1. Khi nào tạo

Ví dụ: chọn policy JWT/refresh, thay chủ quản Person, chọn mô hình lịch sử sở hữu, quyết định contract ghi thu/VOID hoặc thay quy trình migration. Quyết định nghiệp vụ cập nhật bản chính tại [domain.md](../domain.md); ADR lưu bối cảnh và lý do, không thay nguồn rule.

## 2. Trạng thái và quyền quyết định

- `Proposed`: phương án đang trao đổi; không được tự chuyển thành xác nhận của chủ dự án.
- `Accepted`: người/nhóm có trách nhiệm đã quyết định, ghi nguồn/thời điểm thật.
- `Superseded`: có quyết định mới thay thế, giữ liên kết và lý do.
- `Rejected`: đã xem xét và không chọn, giữ lý do nếu hữu ích.

Các baseline kỹ thuật v0.2 nằm ở AGENTS/architecture. Person thuộc Identity là baseline tổ chức code; thay đổi có hệ quả đáng kể thì ghi ADR. Điểm mở nghiệp vụ nằm ở `domain.md`, không tạo danh sách câu hỏi thứ hai.

## Danh sách ADR

- [ADR-001: Rà soát toàn diện, Hardening bảo mật & Refactor kiến trúc (2026-12-20)](ADR-001-full-audit-and-refactor.md) — `Accepted` (chờ kiểm chứng đầy đủ trên MySQL test & PR review)

## 3. Mẫu

Tên file: `ADR-NNN-short-topic.md`. Khi tạo, dùng ID tiếp theo còn trống.

```markdown
# ADR-NNN: Chủ đề

Trạng thái: Proposed
Ngày: ngày thực tế
Người/nhóm quyết định: chưa xác định
Nguồn xác nhận: chưa có
Backlog / điểm mở liên quan: BM-xxx / O-xx

## Bối cảnh
Vấn đề, ràng buộc và bằng chứng hiện có.

## Các phương án
Lựa chọn hợp lý cùng chi phí/hệ quả cần so sánh.

## Quyết định
Phương án được chọn hoặc đề xuất; không nhập nhằng hai trạng thái.

## Hệ quả và cách kiểm chứng
Tác động code/API/schema/security/test, giới hạn được chấp nhận.

## Tài liệu phải cập nhật
Nguồn rule/architecture/contract/backlog liên quan.

## Thay thế
Liên kết ADR cũ/mới nếu có.
```

Khi quyết định được chốt, cập nhật tài liệu chịu trách nhiệm và tham chiếu ADR. Không sửa lịch sử để giả vờ phương án cũ chưa từng tồn tại.
