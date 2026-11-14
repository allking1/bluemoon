# Hướng dẫn cho GitHub Copilot

Mọi luật của dự án nằm ở [`AGENTS.md`](../AGENTS.md) ở gốc repo. **Đọc `AGENTS.md` trước khi đề xuất hoặc sửa code**, rồi đọc tài liệu theo bảng ở cuối file đó khi việc cần tới. Không chép luật vào file này; đổi luật thì sửa `AGENTS.md` hoặc `docs/conventions.md`.

Ba luật hay bị vi phạm nhất (chi tiết ở `AGENTS.md` mục 7–8):

- Chỉ sửa file thuộc module người dùng phụ trách (`docs/conventions.md` mục 8). Cần sửa module khác hoặc `shared/`, `security/`, `SecurityConfig`, `GlobalExceptionHandler`, `pom.xml` thì dừng lại và viết đề xuất cho người sở hữu.
- Module khác chỉ được dùng qua `shared`, `security.CurrentAccount` và `<module>.api`; không import `entity`, `repository`, `dto`, `service` nội bộ của module khác.
- Không reformat hoặc sắp lại import ở file không thuộc nhiệm vụ.
