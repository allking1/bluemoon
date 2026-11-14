@AGENTS.md

# Ghi chú riêng cho Claude Code

Claude Code không tự đọc `AGENTS.md`; dòng `@AGENTS.md` ở trên nạp nó vào. Mọi luật của dự án nằm ở `AGENTS.md` (gồm mục 7 Ranh giới module, mục 8 Khi AI làm việc, và bảng tài liệu). File này chỉ giữ phần riêng của Claude Code; không chép luật vào đây.

## Khi được yêu cầu review

- Dùng `/review-branch <nhánh> <BM-id>` (skill ở `.claude/skills/review-branch/SKILL.md`).
- Chỉ đọc và nhận xét: không sửa code, không commit, không push, không merge.
- Ghi kết quả vào thư mục `.review/` (đã gitignore).
