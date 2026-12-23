# BlueMoon Backend

Backend quản lý chung cư BlueMoon, viết mới từ khung Spring Boot. Repository chứa backend REST API (`src/`), web frontend (`frontend/`) và cấu hình triển khai production (`deploy/`); tài liệu cập nhật ngày `2026-12-19`.

## 1. Bắt đầu tại đây

1. Người mới đọc README này, [AGENTS.md](AGENTS.md) và [CONTRIBUTING.md](CONTRIBUTING.md).
2. Trước khi nhận chức năng, đọc [nghiệp vụ](docs/domain.md), [backlog item](docs/backlog.md) và sprint liên quan.
3. Khi code, theo [kiến trúc](docs/architecture.md), [cách chạy](docs/development.md) và [Definition of Done](docs/testing.md).

AI dùng cùng tài liệu với thành viên nhóm; không cần đọc chat hoặc truy cập BlueMoon cũ để hiểu baseline. Khi giao việc, nêu backlog ID, mục tiêu và phạm vi được sửa. Ví dụ:

> Đọc AGENTS.md, BM-002 và Sprint 1. Làm rõ các quyết định token còn mở trước khi triển khai; tiếp tục phần độc lập, không tự chốt nghiệp vụ.

## 2. Hiện trạng có thể kiểm tra

| Thành phần | Trạng thái |
|---|---|
| Stack Backend | Spring Boot 4.0.11, Java/compiler release 25, Maven Wrapper 3.9.15; theo `pom.xml` |
| Dependency chính | Spring MVC, Data JPA, Security, Validation, MySQL Connector/J, Flyway, JJWT 0.12.6, Jackson JSR310, Springdoc OpenAPI 3.2.0, Apache POI 5.4.1 (Excel `.xlsx`) |
| Modules Backend | Đã triển khai 8 module nghiệp vụ (`identity`, `property`, `residency`, `billing`, `collection`, `contribution`, `notification`, `chatbot`) cùng nền `shared`/`security`; còn `reporting` (`BM-017`/`BM-018`) dự kiến Sprint 5 |
| Database & Migration | MySQL 8 + Flyway `ddl-auto: validate`, 16 migration (`V1`, `V3`–`V17`) tại `src/main/resources/db/migration/` |
| Kiểm chứng Backend | `.\mvnw.cmd verify` trên MySQL 8.4 trống (`bluemoon_test`, Flyway `V1`, `V3`–`V17`): **499/499 tests PASS**, `BUILD SUCCESS` (nhánh `refactor/full-audit-hardening`, [ADR-001](docs/decisions/ADR-001-full-audit-and-refactor.md)) |
| Web Frontend & Deploy | React/Vite/TypeScript tại `frontend/` (đã gỡ dev mock, `oxlint` 0 lỗi, `tsc -b && vite build` PASS, có Playwright E2E) và Docker Compose production + Nginx/TLS tại [deploy/README.md](deploy/README.md) |
| API Contracts | Đầy đủ tài liệu từng module tại `docs/api/` (`identity`, `property`, `residency`, `billing`, `collection`, `contribution`, `notification`, `chatbot`) |
| Git & Sprint | Đã hoàn thành Sprint 1–4 (PR #6–#27 đã merge `origin/main`); xem [roadmap.md](docs/roadmap.md) và [backlog.md](docs/backlog.md) |

Mục này mô tả code/config thực tế. Roadmap, sơ đồ và checklist không phải bằng chứng đã triển khai. BM-001 thiết lập nền chạy/test/DB trước các chức năng phụ thuộc.

## 3. Bản đồ tài liệu

| Tài liệu | Trách nhiệm |
|---|---|
| [AGENTS.md](AGENTS.md) | Luật code và làm việc dành cho AI; ngắn, áp dụng toàn repo |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Một người làm một chức năng: nhánh -> code/test/migration -> PR -> merge |
| [conventions.md](docs/conventions.md) | Quy ước nhóm hằng ngày: test MySQL, mã lỗi, migration, ngày giờ, quyền và phân vùng sở hữu file |
| [domain.md](docs/domain.md) | Phạm vi, luật kế thừa mới nhất, role và các câu hỏi còn mở |
| [architecture.md](docs/architecture.md) | Module, DTO, dependency, API và SQL migration |
| [Sơ đồ package](src/main/java/com/project/bluemoon/README.md) | Nơi đặt code và trách nhiệm từng thư mục |
| [development.md](docs/development.md) | Điều kiện môi trường, cấu hình và lệnh chạy |
| [frontend/README.md](frontend/README.md) | Cách chạy web frontend cùng backend dev trong container; [DESIGN.md](frontend/DESIGN.md) cho hệ thiết kế |
| [deploy/README.md](deploy/README.md) | Triển khai production bằng Docker Compose, Nginx, HTTPS và backup/restore |
| [demo/README.md](demo/README.md) | Chạy demo LAN một lệnh bằng Docker Compose + dữ liệu mẫu tự nạp (tách biệt hoàn toàn với `deploy/`, không dùng cho production) |
| [testing.md](docs/testing.md) | Test theo rủi ro, bằng chứng và DoD |
| [agile.md](docs/agile.md) | Vai trò, Planning/Daily/Review/Retro và nguồn trạng thái |
| [roadmap.md](docs/roadmap.md) | Dự báo sprint, điều chỉnh theo kết quả thực tế |
| [backlog.md](docs/backlog.md) | Danh sách việc, acceptance và trạng thái duy nhất |
| [Sprint 1](docs/sprints/sprint-01.md) · [Sprint 2](docs/sprints/sprint-02.md) · [Sprint 3](docs/sprints/sprint-03.md) · [Sprint 4](docs/sprints/sprint-04.md) · [Sprint 5](docs/sprints/sprint-05.md) / [mẫu sprint](docs/sprints/template.md) | Goal, phạm vi, kế hoạch track song song, kiểm chứng và kết quả từng sprint |
| [Quyết định](docs/decisions/README.md) | Lưu bối cảnh, lý do và nguồn chốt thay đổi đáng kể |

## 4. Cách đọc quyết định

- **CONFIRMED:** chủ dự án xác nhận trực tiếp cho bản viết mới.
- **INHERITED:** luật chốt mới nhất của BlueMoon cũ được đưa vào baseline để tiếp tục refine; ghi nguồn trong `domain.md`. Không đồng nghĩa ERD/DDL cũ được duyệt cho repo này.
- **BASELINE:** quy ước kỹ thuật đang áp dụng, có thể sửa có chủ đích.
- **PROPOSED / OPEN:** đề xuất hoặc điểm chưa đủ quyết định; không tự biến thành yêu cầu đã chốt.
- **IMPLEMENTED:** có code và bằng chứng kiểm chứng; cập nhật trạng thái theo DoD.

Yêu cầu mới của chủ dự án thay thế quy ước khi có chỉ dẫn rõ. Nếu phát hiện mâu thuẫn ảnh hưởng nghiệp vụ/quyền/dữ liệu, nêu đúng điểm cần chốt và tiếp tục phần độc lập; không nhập lại thiết kế đã bị thay thế từ nguồn cũ.
