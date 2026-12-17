# BlueMoon Backend

Backend quản lý chung cư BlueMoon, viết mới từ khung Spring Boot. Repository chứa backend REST API và web frontend (`frontend/`); bộ tài liệu v0.2 cập nhật ngày 2026-10-24.

## 1. Bắt đầu tại đây

1. Người mới đọc README này, [AGENTS.md](AGENTS.md) và [CONTRIBUTING.md](CONTRIBUTING.md).
2. Trước khi nhận chức năng, đọc [nghiệp vụ](docs/domain.md), [backlog item](docs/backlog.md) và sprint liên quan.
3. Khi code, theo [kiến trúc](docs/architecture.md), [cách chạy](docs/development.md) và [Definition of Done](docs/testing.md).

AI dùng cùng tài liệu với thành viên nhóm; không cần đọc chat hoặc truy cập BlueMoon cũ để hiểu baseline. Khi giao việc, nêu backlog ID, mục tiêu và phạm vi được sửa. Ví dụ:

> Đọc AGENTS.md, BM-002 và Sprint 1. Làm rõ các quyết định token còn mở trước khi triển khai; tiếp tục phần độc lập, không tự chốt nghiệp vụ.

## 2. Hiện trạng có thể kiểm tra

| Thành phần | Trạng thái |
|---|---|
| Stack | Spring Boot 4.0.0, Java/compiler release 25, Maven Wrapper 3.9.15; theo `pom.xml` và wrapper properties |
| Dependency có sẵn | Spring MVC, JPA, Security, Validation, MySQL connector, JJWT 0.12.6, Jackson JSR310, H2 (test scope) |
| Source | Module Identity hoàn chỉnh (Controller, Service, Repository, Entity, DTO, Security Filter, Global Exception Handler); 6 module còn lại giữ cấu trúc khung |
| Database | Flyway migration `V1__create_identity.sql` và `V2__create_refresh_token_and_audit_log.sql` sẵn sàng |
| Kiểm chứng Maven | `clean verify` BUILD SUCCESS; 40 test (Unit test + MockMvc/H2 Integration test) PASS 100% |
| JWT / Bảo mật | HMAC SHA-256 access JWT, Refresh Token rotation (family id, SHA-256 hash, reuse detection, absolute expiry 7 ngày), credentials version invalidation, lockout policy |
| API Contract | 20 endpoint Identity được định nghĩa chi tiết tại [docs/api/identity.md](docs/api/identity.md) |
| Git | Thư mục hiện chưa được Git nhận diện là repository; chưa có remote/nhánh/commit |

Mục này mô tả code/config thực tế. Roadmap, sơ đồ và checklist không phải bằng chứng đã triển khai. BM-001 thiết lập nền chạy/test/DB trước các chức năng phụ thuộc.

## 3. Bản đồ tài liệu

| Tài liệu | Trách nhiệm |
|---|---|
| [AGENTS.md](AGENTS.md) | Luật code và làm việc dành cho AI; ngắn, áp dụng toàn repo |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Một người làm một chức năng: nhánh -> code/test/migration -> PR -> merge |
| [domain.md](docs/domain.md) | Phạm vi, luật kế thừa mới nhất, role và các câu hỏi còn mở |
| [architecture.md](docs/architecture.md) | Module, DTO, dependency, API và SQL migration |
| [Sơ đồ package](src/main/java/com/project/bluemoon/README.md) | Nơi đặt code và trách nhiệm từng thư mục |
| [development.md](docs/development.md) | Điều kiện môi trường, cấu hình và lệnh chạy |
| [frontend/README.md](frontend/README.md) | Cách chạy web frontend cùng backend dev trong container; [DESIGN.md](frontend/DESIGN.md) cho hệ thiết kế |
| [testing.md](docs/testing.md) | Test theo rủi ro, bằng chứng và DoD |
| [agile.md](docs/agile.md) | Vai trò, Planning/Daily/Review/Retro và nguồn trạng thái |
| [roadmap.md](docs/roadmap.md) | Dự báo sprint, điều chỉnh theo kết quả thực tế |
| [backlog.md](docs/backlog.md) | Danh sách việc, acceptance và trạng thái duy nhất |
| [Sprint 1](docs/sprints/sprint-01.md) / [mẫu sprint](docs/sprints/template.md) | Goal, phạm vi ứng viên, kế hoạch và kết quả sprint |
| [Quyết định](docs/decisions/README.md) | Lưu bối cảnh, lý do và nguồn chốt thay đổi đáng kể |

## 4. Cách đọc quyết định

- **CONFIRMED:** chủ dự án xác nhận trực tiếp cho bản viết mới.
- **INHERITED:** luật chốt mới nhất của BlueMoon cũ được đưa vào baseline để tiếp tục refine; ghi nguồn trong `domain.md`. Không đồng nghĩa ERD/DDL cũ được duyệt cho repo này.
- **BASELINE:** quy ước kỹ thuật đang áp dụng, có thể sửa có chủ đích.
- **PROPOSED / OPEN:** đề xuất hoặc điểm chưa đủ quyết định; không tự biến thành yêu cầu đã chốt.
- **IMPLEMENTED:** có code và bằng chứng kiểm chứng; cập nhật trạng thái theo DoD.

Yêu cầu mới của chủ dự án thay thế quy ước khi có chỉ dẫn rõ. Nếu phát hiện mâu thuẫn ảnh hưởng nghiệp vụ/quyền/dữ liệu, nêu đúng điểm cần chốt và tiếp tục phần độc lập; không nhập lại thiết kế đã bị thay thế từ nguồn cũ.
