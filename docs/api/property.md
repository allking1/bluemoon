# Property API — BM-006 Unit

**Trạng thái:** Proposed. Cần nhóm xác nhận O-01 (quyền endpoint), O-05 (field/validation/trạng thái) và O-11 (JSON, pagination, mã lỗi) trước khi coi đây là contract chính thức.

**Phạm vi:** BM-006 quản lý unit cơ bản. Sở hữu, đại diện chịu phí, BUILDING_TENANT và chuyển nhượng thuộc BM-007.

**Base path:** `/api/v1/units`. Request/response JSON dùng `camelCase`. Thời điểm trả về theo UTC dạng ISO-8601. Không seed danh sách căn thật.

## Quyền

**Phương án đang đề xuất:** cả 5 endpoint yêu cầu account `ACTIVE` và authority `ROLE_MANAGER`. Identity/Security tạo principal từ account và role tin cậy; Property lấy account ID từ principal, kiểm tra trạng thái/quyền cho use case unit. Client không gửi account ID hay role để tự cấp quyền. Quyền ADMIN đối với endpoint unit cần xác nhận ở O-01; không mặc định ADMIN có quyền MANAGER.

**Tình trạng tích hợp:** `SecurityPropertyActor` đã được commit trên nhánh BM-006 để lấy account ID và trạng thái từ `UserPrincipal`, đồng thời kiểm tra `ROLE_MANAGER`. Nhánh này hiện chưa có Java code Identity nên phần actor chưa biên dịch độc lập và quyền API chưa được kiểm chứng qua JWT/Security filter. Sau khi ghép Identity, phải chạy test HTTP cho account MANAGER ACTIVE, account không đủ quyền và account không hợp lệ trước khi xác nhận quyền đã đạt.

## Dữ liệu

Request dùng cho tạo/thay DRAFT:

```json
{
  "unitCode": "A-101",
  "floorNumber": 1,
  "unitType": "APARTMENT",
  "billableAreaM2": 75.50
}
```

| Field request | Quy tắc đề xuất hiện tại |
|---|---|
| `unitCode` | Bắt buộc, không trắng; request tối đa 40 ký tự. Service trim rồi uppercase; mã sau chuẩn hóa phải duy nhất. Ký tự cho phép và giới hạn độ dài **sau** chuẩn hóa cần chốt O-05. |
| `floorNumber` | Bắt buộc, kiểu số nguyên phù hợp `Short`; miền tầng âm/0/tối đa cần chốt O-05. |
| `unitType` | Bắt buộc: `APARTMENT`, `PENTHOUSE`, `KIOSK` theo L-01. |
| `billableAreaM2` | Có thể `null` khi DRAFT; nếu có phải > 0, tối đa 10 chữ số phần nguyên và 2 chữ số thập phân. ACTIVE phải có diện tích. |

`id`, `status`, `activatedAt`, `createdAt`, `createdByAccountId`, `version` do server quản lý, không phải field mà client được phép đặt. **Việc trả 400 hay bỏ qua field JSON lạ/chỉ đọc cần chốt và test**; hiện không cam kết rằng gửi thêm field sẽ bị từ chối.

Response DRAFT (ví dụ):

```json
{
  "id": 7,
  "unitCode": "A-101",
  "floorNumber": 1,
  "unitType": "APARTMENT",
  "billableAreaM2": null,
  "status": "DRAFT",
  "activatedAt": null,
  "createdAt": "2026-10-30T00:00:00Z",
  "version": 0
}
```

Sau activate, `status` là `ACTIVE`, `activatedAt` là thời điểm UTC và `billableAreaM2` khác `null`. `createdByAccountId` được lưu nội bộ để truy vết, không trả trong UnitResponse.

## Endpoint

| Method/path | Request | Thành công | Ghi chú |
|---|---|---|---|
| `POST /api/v1/units` | Body request ở trên | `201`, UnitResponse, `Location: /api/v1/units/{id}` | Tạo DRAFT; `billableAreaM2` có thể null. |
| `GET /api/v1/units/{id}` | Không có body | `200`, UnitResponse | Xem DRAFT hoặc ACTIVE. |
| `GET /api/v1/units?page=0&size=20` | Query `page`, `size` | `200`, PageResponse | Mặc định page=0, size=20; page ≥ 0, size 1..100; sắp theo `id` tăng dần. |
| `PUT /api/v1/units/{id}/draft` | Body request ở trên | `200`, UnitResponse | Thay các field được phép khi unit còn DRAFT. |
| `POST /api/v1/units/{id}/activate` | Không có body | `200`, UnitResponse | Chỉ DRAFT có diện tích mới kích hoạt được. |

Ví dụ PageResponse:

```json
{
  "items": [{
    "id": 7,
    "unitCode": "A-101",
    "floorNumber": 1,
    "unitType": "APARTMENT",
    "billableAreaM2": 75.50,
    "status": "ACTIVE",
    "activatedAt": "2026-10-30T01:00:00Z",
    "createdAt": "2026-10-30T00:00:00Z",
    "version": 1
  }],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

**Sau ACTIVE:** phương án code hiện chặn mọi PUT qua `/draft`. Luật L-04 chỉ bắt buộc diện tích bất biến; nhóm cần xác nhận ở O-05 có cho sửa trường khác bằng quy trình riêng không. Không sửa/lưu lịch sử diện tích trong BM-006/V1.

## Lỗi

Lỗi Property do ứng dụng xử lý trả `ProblemDetail` có property `code`; không trả stack trace, SQL hoặc secret. Bảng dưới mô tả **mã hiện có/đề xuất**, cần nhóm xác nhận O-11:

| Tình huống | HTTP | `code` |
|---|---:|---|
| Request vi phạm validation, ví dụ mã trắng/thiếu field/diện tích 0 | 400 | `VALIDATION_ERROR` |
| JSON hỏng hoặc `unitType` lạ | 400 | `INVALID_JSON` |
| Path/query sai kiểu, ví dụ `page=abc` hoặc ID không phải số | 400 | `INVALID_PARAMETER` |
| Page/size là số nhưng ngoài giới hạn | 400 | `INVALID_PAGE` |
| Unit không tồn tại | 404 | `UNIT_NOT_FOUND` |
| Mã unit trùng, kể cả pre-check hoặc UNIQUE DB chặn | 409 | `UNIT_CODE_ALREADY_EXISTS` |
| PUT unit đã ACTIVE | 409 | `UNIT_NOT_DRAFT` |
| Activate unit không còn DRAFT hoặc chưa có diện tích | 409 | `UNIT_CANNOT_ACTIVATE` |
| FK/CHECK DB khác bị vi phạm khi ghi | 409 | `UNIT_CONSTRAINT` |
| Chưa xác thực/token không hợp lệ | 401 | Cần thống nhất mã/body với Identity |
| Không đủ quyền hoặc account chưa ACTIVE | 403 theo phương án quyền | Cần thống nhất mã/body với Identity |

`UNIT_CODE_INVALID` hiện là guard trong service khi mã null/blank; ở public HTTP, `@Valid` thường chặn trước và trả `VALIDATION_ERROR`. Không mô tả hai mã là cùng phản hồi cho một request nếu chưa test đường đi cụ thể.

Ví dụ lỗi duplicate:

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "Unit code already exists",
  "code": "UNIT_CODE_ALREADY_EXISTS"
}
```

**Còn cần chốt:** ID bằng 0/âm trả 400 hay 404; code/body 401/403 do SecurityConfig Identity tạo; có từ chối field JSON lạ hay chỉ bỏ qua; quyền ADMIN; miền tầng và quy tắc mã sau chuẩn hóa. Cập nhật bảng này, code và test cùng lúc sau khi nhóm quyết định.
