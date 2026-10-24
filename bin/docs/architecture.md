# Kiến trúc backend

**Trạng thái:** BASELINE kỹ thuật v0.2; chi tiết schema/contract còn refine theo [domain.md](domain.md). Đã có khung thư mục, chưa có lớp nghiệp vụ. Xem [sơ đồ package](../src/main/java/com/project/bluemoon/README.md).

## 1. Các quyết định nền

- Một ứng dụng Spring Boot triển khai như một khối, tổ chức module theo nghiệp vụ.
- Một MySQL database cho baseline. Module có ranh giới trong code; không cần mỗi module là Maven project hoặc một service riêng.
- Ba tầng logic chính: giao tiếp HTTP, nghiệp vụ ứng dụng, truy cập dữ liệu; database nằm sau persistence.
- Không có JavaFX/FXML hoặc view server trong phạm vi này. API client bên ngoài có thể là web hoặc công cụ kiểm thử.

```text
HTTP Client
    -> Controller + Request/Response DTO
    -> Service (use case, authorization, transaction, mapping)
    -> Repository (JPA/query)
    -> MySQL
```

Đây là kiến trúc thực dụng có phân tầng, không bắt buộc tách domain model và JPA entity thành hai bộ class ngay từ đầu. Không tuyên bố clean architecture thuần túy khi code vẫn dùng JPA annotation trong entity.

## 2. Cấu trúc đích

```text
src/main/java/com/project/bluemoon/
  BluemoonApplication.java
  config/
  security/                   # tích hợp Spring Security, current actor
  shared/
    exception/                # ProblemDetail/advice, mã lỗi dùng chung thực sự
    time/                     # Clock/zone configuration khi cần
  identity/
    controller/
    service/
    repository/
    entity/
    dto/request/
    dto/response/
    mapper/                   # chưa tạo; chỉ thêm helper khi cần
  property/                   # tổ chức tương tự theo nhu cầu thực
  residency/
  billing/
  collection/
  contribution/
  reporting/

src/main/resources/
  application.properties
  db/migration/               # chỉ tạo khi triển khai Flyway

src/test/java/com/project/bluemoon/
  identity/                   # phản chiếu module đang kiểm thử
  ...
src/test/resources/           # fixture/config cho môi trường test
```

Theo yêu cầu chuẩn bị khung cho nhóm, bảy module đã có `controller`, `service`, `repository`, `entity`, `dto/request`, `dto/response`; thư mục rỗng được giữ bằng `.gitkeep`. Chưa tạo class/CRUD hoặc `mapper`. Phần migration và cây test trong sơ đồ là cấu trúc đích. Schema/ERD được viết cùng thiết kế chức năng trong `docs/`; SQL thực thi chỉ có một nguồn tại `src/main/resources/db/migration/`, không tạo thư mục SQL song song ở root.

## 3. Trách nhiệm và hướng phụ thuộc

| Thành phần | Được làm | Không làm |
|---|---|---|
| Controller | Binding HTTP, `@Valid`, actor, gọi service, trả `ResponseEntity<DTO>` hoặc `ResponseEntity<Void>` | Mapping entity/DTO, SQL, repository, transaction nghiệp vụ, tính phí |
| Service | Rule nghiệp vụ, quyền theo đối tượng, transaction, mapping entity/DTO và trả DTO | `ResponseEntity`, HTTP request/response, mở connection thô |
| Repository | Nơi duy nhất chứa/thực thi JPQL/native SQL của ứng dụng; CRUD, lock/fetch plan, projection | HTTP, điều phối nhiều use case, tự cấp quyền |
| Entity | Trạng thái, quan hệ và bất biến cục bộ khi phù hợp | Gọi service/repository, tự serialize thành hợp đồng HTTP |
| DTO | Hợp đồng input/output rõ ràng | Đại diện đầy đủ bảng DB, chứa secret hoặc quyền client tự cấp |
| Mapper | Helper chuyển đổi do service gọi khi mapping cần tách | Được controller gọi, truy vấn DB, tính nghiệp vụ, điều phối transaction |

Service chịu trách nhiệm mapping entity sang response DTO và trả DTO; controller chỉ bọc kết quả trong `ResponseEntity<DTO>`. Mapping request DTO sang entity cũng thuộc service. Mapper riêng chỉ là helper của service khi cần; controller không thực hiện mapping.

Dependency liên module đề xuất:

- `identity`: Person chuẩn, account/role/xác minh/token; không phụ thuộc module tài chính hoặc property/residency để tự suy quyền.
- `property` -> contract Person của `identity`; quản lý tài sản/sở hữu/người chịu phí, không phụ thuộc module tài chính.
- `residency` -> contract Person của `identity` và tài sản của `property`.
- `billing` -> contract đọc/snapshot `property`; chưa đọc dữ liệu thu tiền để sinh khoản phí.
- `contribution` -> contract hộ của `residency`; sở hữu chiến dịch và xác nhận đối tượng đóng góp hợp lệ, không gọi ngược collection để ghi tiền.
- `collection` -> contract nghĩa vụ thu của `billing`; khi triển khai đóng góp, dùng thêm contract mục tiêu từ `contribution`. Collection điều phối payment/receipt cho cả hai mục đích, có transaction/lock phù hợp; không tạo chu kỳ gọi ngược.
- `reporting` -> contract đọc/projection của các module nguồn; các module nguồn không phụ thuộc ngược vào reporting.

Person thuộc `identity` theo baseline tổ chức code; module khác tham chiếu hồ sơ chuẩn qua contract. Schema và nguồn bootstrap cần refine ở O-04, quyền endpoint ở O-01. Nếu reporting cần join liên bảng, tạo read-model repository chuyên biệt có phạm vi/owner rõ; SQL vẫn ở repository, không chuyển vào service/report DTO.

## 4. Persistence và database migration

### Khi nào phải có SQL

**Mọi thay đổi thực sự đối với schema hoặc dữ liệu danh mục bắt buộc của release phải có SQL migration versioned, đi cùng code trong một PR.** Migration không thay cho các lệnh CRUD chạy khi người dùng sử dụng tính năng.

| Thay đổi | Yêu cầu migration |
|---|---|
| Entity mới cần bảng mới, field persist cần cột mới, đổi tên cột/bảng, kiểu/độ dài/nullability | Có |
| Đổi quan hệ, bảng liên kết, FK, UNIQUE, CHECK, index hoặc enum lưu trong DB | Có nếu cấu trúc/dữ liệu DB cần thay đổi |
| Thêm/sửa dữ liệu danh mục bắt buộc của release hoặc chuyển đổi dữ liệu cũ | Có; rule/giá trị phải được chốt |
| DTO, field tính toán/`@Transient`, đổi tên field Java nhưng giữ mapping cột cũ | Không, nếu DB không đổi |
| Sửa service/controller, query hoặc thêm mapping cho bảng đã tồn tại đúng schema | Không, nếu không cần thay đổi DB |
| Dữ liệu người dùng tạo/sửa qua chức năng thông thường hoặc fixture test | Không đưa vào migration production |

### Nơi lưu và version

- Nguồn schema duy nhất: SQL Flyway tại `src/main/resources/db/migration/`. Ví dụ tên file: `V001__init_identity.sql`, `V002__add_phone_to_user_account.sql`; đây chỉ là minh họa, chưa tạo migration thật.
- Dùng version số nguyên tăng dần, duy nhất trong repo. Chọn version kế tiếp sau khi cập nhật `main`, kiểm tra lại trước merge; một migration có thể chứa nhiều thay đổi liên quan của chức năng.
- Migration đã merge hoặc áp dụng vào DB dùng chung là bất biến. Sửa sai bằng migration mới; không đổi checksum/history hoặc bật cơ chế bỏ qua để che lỗi.
- Khi hai nhánh trùng version hoặc bản nháp bị đứng trước version mới trên `main`, điều chỉnh version **bản nháp chưa merge/chưa áp dụng dùng chung** rồi chạy lại trên DB test mới. Không sửa lịch sử DB dùng chung để khớp nhánh cá nhân.

### An toàn dữ liệu và kiểm chứng

- Khi thêm cột bắt buộc vào bảng có dữ liệu: chọn cách bổ sung/backfill hợp lệ trước khi siết `NOT NULL`. Không dùng giá trị giả cho đủ constraint. Đổi kiểu, xóa cột/bảng hoặc thay quan hệ phải nêu tác động và cách giữ/chuyển/khôi phục dữ liệu.
- Không giả định toàn bộ SQL file được rollback khi lỗi: MySQL có DDL gây implicit commit. Nếu migration thất bại, kiểm tra trạng thái thực tế và lập cách sửa tiến/khôi phục; không mặc định chạy lại, `clean`, `repair` hoặc xóa schema history.
- Chạy chuỗi migration trên MySQL từ DB trống; nếu có version trước, kiểm tra thêm đường nâng cấp với dữ liệu giả đại diện. Xác nhận dữ liệu, constraint/index cần thiết và JPA mapping sau nâng cấp. Chạy migrate lần nữa không được làm phát sinh thay đổi/trùng dữ liệu; không cần thêm `IF NOT EXISTS` để che schema sai.
- PR ghi version/file migration, tác động dữ liệu, điều kiện triển khai và bằng chứng test; không cần migration thì ghi lý do. Đây là điều kiện Done, không phải việc để sau khi merge.
- Flyway phải được thiết lập trong BM-001 trước chức năng có DB. Khi triển khai, dùng `ddl-auto=validate`, `open-in-view=false`; không để Hibernate tự tạo/cập nhật schema hoặc dùng `schema.sql`/`data.sql` làm nguồn khởi tạo song song. Hiện chưa thay cấu hình runtime.

### Tính nhất quán nghiệp vụ

- Một use case ghi nhiều bước đặt transaction tại service; thiết kế constraint cùng code, không chỉ kiểm tra trước khi ghi.
- Lịch sử sở hữu/cư trú và price version cần quy tắc hiệu lực/biên ngày và concurrency; không mặc định optimistic lock giải quyết mọi overlap. Theo baseline V1, diện tích cố định sau ACTIVE, không xây lịch sử diện tích; hóa đơn giữ snapshot đầu vào khi phát hành.
- Hủy/thay thế invoice và VOID payment tuân theo L-08/L-11 trong `domain.md`. Không mở API sửa tiền invoice đã phát hành, hard-delete tiền đã ghi nhận, refund/prepayment ngoài phạm vi.
- MySQL version, collation, identifier case và dialect cần được ghi lại khi thiết lập môi trường. Chưa chọn một version MySQL giả định trong tài liệu này.

## 5. Hợp đồng HTTP và Identity

- Prefix dự án: `/api/v1`; JSON request/response dùng `camelCase`.
- Trước controller, tạo/cập nhật contract chức năng tại `docs/api/<module>.md` khi bắt đầu triển khai: method/path, request/response mẫu, field được ghi/đọc, status/lỗi, role/quyền đối tượng, pagination/date/time/amount. Nếu chọn OpenAPI, dùng nó làm nguồn contract duy nhất thay vì duy trì bản Markdown trùng. Chưa tạo contract rỗng hoặc endpoint giả.
- Error dùng `ProblemDetail` kèm mã nghiệp vụ ổn định khi cần; không expose stack trace, query hoặc secret. Trường server quản lý (role, actor, tổng tiền, trạng thái tin cậy) không nhận như giá trị được phép tự gán từ request.
- Controller nhận request DTO và trả `ResponseEntity<ResponseDTO>`. Service mapping entity -> DTO trước khi rời phạm vi đọc dữ liệu, trả DTO và không dùng `ResponseEntity`.
- Bốn role ADMIN/MANAGER/ACCOUNTANT/USER và scope invoice theo `domain.md`; ADMIN không mặc định được mọi nghiệp vụ. Backend kiểm tra account ACTIVE/Person đã xác minh và invoice.billed_person_id cho USER, không dùng chủ/hộ/người nộp hiện tại để mở quyền xem hóa đơn quá khứ.
- Sprint 1 theo hướng access JWT + refresh token. Dạng refresh, TTL, issuer/audience, key management, logout, role change và account disabling cần được refine ở O-02.
- Đề xuất ban đầu cho web: refresh secret ngẫu nhiên, chỉ lưu hash, rotation; cách truyền/lưu credential vẫn OPEN, cần thiết kế CORS/CSRF/cookie tương ứng. Không tự xây thuật toán crypto.

Chưa đặt tên endpoint auth hoặc schema bảng như hợp đồng đã duyệt. Trong sprint plan, acceptance mô tả hành vi trước; contract cụ thể được viết trước code của story.

## 6. Tài liệu và mở rộng

`AGENTS.md` sở hữu quy tắc thực thi/review; file này giải thích tổ chức và lý do. `domain.md` sở hữu phạm vi/nghiệp vụ; `backlog.md` sở hữu trạng thái công việc. Thay đổi đáng kể ghi quyết định trong `docs/decisions/`, cập nhật file chịu trách nhiệm thay vì sao chép nhiều bản.

Tham khảo: [cấu trúc Spring Boot](https://docs.spring.io/spring-boot/reference/using/structuring-your-code.html), [Spring Data JPA transaction](https://docs.spring.io/spring-data/jpa/reference/jpa/transactions.html), [Spring MVC validation](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-controller/ann-methods/requestbody.html).

Migration: [Spring Boot database initialization](https://docs.spring.io/spring-boot/how-to/data-initialization.html), [Flyway versioned migrations](https://documentation.red-gate.com/fd/versioned-migrations-273973333.html), [MySQL implicit commit](https://dev.mysql.com/doc/refman/8.4/en/implicit-commit.html). Chọn SQL/version số nguyên/cùng PR là quy ước BlueMoon; không phải mọi công cụ migration đều bắt buộc cách này.
