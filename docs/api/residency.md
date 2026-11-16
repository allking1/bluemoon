# Residency API

## Tạo hộ với chủ hộ ban đầu

- **Method/path:** `POST /api/v1/households`
- **Quyền:** account `ACTIVE` có role `MANAGER`; account và role lấy từ access token, không nhận từ body.
- **Request:**

```json
{
  "householdCode": "H-001",
  "headPersonId": 15,
  "validFrom": "2026-11-11"
}
```

`householdCode` không được trắng, tối đa 40 ký tự trong request; hệ thống bỏ khoảng trắng đầu/cuối trước khi lưu. `headPersonId` phải dương và tham chiếu Person hiện có. `validFrom` là ngày bắt đầu hiệu lực của chủ hộ, lưu theo khoảng `[validFrom, validTo)`; API này tạo quan hệ đang mở (`validTo = null`). Theo quyết định BM-008 đã xác nhận, `validFrom` được phép là ngày quá khứ hoặc tương lai.

- **Response `201 Created`:**

```json
{
  "householdId": 7,
  "householdCode": "H-001",
  "status": "ACTIVE",
  "headMembershipId": 12,
  "headPersonId": 15,
  "validFrom": "2026-11-11",
  "closedOn": null,
  "createdAt": "2026-11-11T08:00:00Z"
}
```

- **Lỗi:** `400` khi body sai định dạng/validation; `401` khi chưa xác thực; `403` khi account không ACTIVE hoặc thiếu `MANAGER`; `404` khi Person không tồn tại; `409 HOUSEHOLD_CODE_EXISTS` khi mã hộ đã có; `409 PERSON_MEMBERSHIP_OVERLAP` khi Person đã thuộc một hộ ở khoảng chồng lấn; `409 HOUSEHOLD_CONSTRAINT` nếu constraint DB phát hiện xung đột đồng thời hoặc tham chiếu thay đổi trong lúc ghi.
- **Tính nguyên tử:** hộ và membership `HEAD` được lưu trong cùng transaction; nếu một bước lỗi thì cả hai không được giữ lại.

## Xem hộ và thành viên

- **Quyền:** account `ACTIVE` có role `MANAGER` hoặc `ACCOUNTANT` cho các API đọc (`GET`); quyền lấy từ access token.
- **`GET /api/v1/households?householdCode=&status=&page=0&size=20`:** tìm kiếm/liệt kê danh sách hộ theo mã hộ (không phân biệt hoa thường, chứa chuỗi, bỏ khoảng trắng đầu/cuối) và trạng thái (`ACTIVE`/`CLOSED`), sắp theo `householdId` tăng dần. `page` từ 0, `size` từ 1 đến 100; mặc định 20. Response `200` là trang `items` (`HouseholdResponse`) cùng `page`, `size`, `totalElements`, `totalPages`. `page`/`size` ngoài giới hạn trả `422 INVALID_PAGE`; chưa xác thực trả `401`; không phải `MANAGER`/`ACCOUNTANT` trả `403`.
- **`GET /api/v1/households/{householdId}`:** trả `200` với cấu trúc `HouseholdResponse` như khi tạo hộ. Các trường `headMembershipId`, `headPersonId`, `validFrom` mô tả HEAD có hiệu lực hôm nay theo `Asia/Ho_Chi_Minh`; nếu hộ chưa bắt đầu, trả HEAD sắp có hiệu lực đầu tiên. `closedOn` là `null` khi ACTIVE; hộ CLOSED có ngày đóng cụ thể. `404` nếu không có hộ.
- **`GET /api/v1/households/{householdId}/memberships?page=0&size=20`:** trả lịch sử membership của hộ, sắp theo `validFrom` rồi `membershipId` tăng dần. `page` từ 0, `size` từ 1 đến 100; mặc định 20. Response `200`:

```json
{
  "items": [
    {
      "membershipId": 12,
      "householdId": 7,
      "personId": 15,
      "role": "HEAD",
      "relationshipToHead": null,
      "validFrom": "2026-11-11",
      "validTo": null,
      "recordedAt": "2026-11-11T08:00:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

Danh sách chỉ trả ID Person, không nhân bản hồ sơ Identity. Hộ không tồn tại trả `404`; `page`/`size` ngoài giới hạn trả `422 INVALID_PAGE`. Tất cả các API đọc trả `401` khi chưa xác thực và `403` khi account không ACTIVE hoặc không có role `MANAGER`/`ACCOUNTANT`.

## Thêm thành viên vào hộ

- **Method/path:** `POST /api/v1/households/{householdId}/memberships`
- **Quyền:** account `ACTIVE` có role `MANAGER`; actor và role `MEMBER` do server xác định.
- **Request:**

```json
{
  "personId": 18,
  "validFrom": "2026-12-01",
  "relationshipToHead": "Vợ"
}
```

`personId` phải dương và tham chiếu Person hiện có. `validFrom` được phép là ngày quá khứ hoặc tương lai, nhưng không được trước `validFrom` của chủ hộ đầu tiên; bằng ngày chủ hộ được phép. `relationshipToHead` là tùy chọn, tối đa 100 ký tự; chuỗi rỗng/khoảng trắng được chuẩn hóa thành `null`. API tạo membership `MEMBER` đang mở (`validTo = null`). Hộ phải ở trạng thái `ACTIVE` và có chủ hộ đang mở. Một Person không được có khoảng membership hộ chính chồng lấn; không thể thêm lại chính chủ hộ như một thành viên.

- **Response `201 Created`:** một `HouseholdMembershipResponse` như phần tử trong danh sách phía trên, với `role = MEMBER` và `relationshipToHead` đã chuẩn hóa.
- **Lỗi:** `400` khi body sai định dạng/validation; `401/403` theo quyền; `404` khi hộ hoặc Person không tồn tại; `409 HOUSEHOLD_CLOSED` khi hộ đã đóng; `409 HOUSEHOLD_HEAD_MISSING` khi hộ không có chủ hộ đang mở; `409 MEMBER_BEFORE_HEAD` khi ngày bắt đầu thành viên trước ngày chủ hộ; `409 PERSON_MEMBERSHIP_OVERLAP` khi Person đã có quan hệ hộ chính chồng lấn; `409 HOUSEHOLD_CONSTRAINT` khi DB phát hiện xung đột đồng thời. Thông báo lỗi nghiệp vụ (`detail`) trả về bằng tiếng Anh; frontend dịch theo mã lỗi.

## Rời thành viên

- **Method/path:** `POST /api/v1/households/{householdId}/memberships/{membershipId}/leave`
- **Quyền:** account `ACTIVE` có role `MANAGER`; người ghi nhận lấy từ token.
- **Request:** `{ "validTo": "2026-12-01" }`. `validTo` là ngày đầu tiên Person không còn là MEMBER; cho phép ngày quá khứ hoặc tương lai, nhưng phải sau `validFrom` của membership.
- **Response `200`:** `HouseholdMembershipResponse` của bản ghi đã kết thúc, gồm `validTo` mới.
- **Lỗi:** `400` body thiếu/sai ngày; `401/403` quyền; `404` hộ hoặc membership không thuộc hộ; `409 HOUSEHOLD_CLOSED`, `MEMBERSHIP_NOT_MEMBER`, `MEMBERSHIP_ALREADY_ENDED` hoặc `INVALID_MEMBERSHIP_END` theo trạng thái/ngày. HEAD phải đổi chủ hộ trước khi rời.

## Đổi chủ hộ

- **Method/path:** `POST /api/v1/households/{householdId}/head-transfers`
- **Quyền:** account `ACTIVE` có role `MANAGER`.
- **Request:** `{ "newHeadMembershipId": 20, "transferDate": "2026-12-01" }`. Chỉ chọn MEMBER đang mở của cùng hộ. `transferDate` được phép ở quá khứ hoặc tương lai, phải sau `validFrom` của HEAD hiện tại và MEMBER được chọn.
- **Response `200`:** `HouseholdChangeResponse` của lần đổi, gồm `changeId`, `type = HEAD_TRANSFER`, `effectiveOn`, ID/Person của hai membership gốc, người và thời điểm ghi nhận. Client dùng `changeId` để hủy lịch chưa hiệu lực; `GET /api/v1/households/{householdId}` cho biết chủ hộ có hiệu lực **hôm nay** theo `Asia/Ho_Chi_Minh`. Giao dịch kết thúc hai membership cũ tại `transferDate`, tạo HEAD mới và MEMBER mới cho chủ cũ từ cùng ngày; lịch sử vai trò được giữ nguyên.
- **Lỗi:** `400` body sai; `401/403` quyền; `404` hộ hoặc membership mới không thuộc hộ; `409 HOUSEHOLD_CLOSED`, `HOUSEHOLD_HEAD_MISSING`, `NEW_HEAD_NOT_MEMBER`, `INVALID_TRANSFER_DATE`, hoặc `HOUSEHOLD_CONSTRAINT` khi ràng buộc DB xung đột.

## Đóng hộ

- **Method/path:** `POST /api/v1/households/{householdId}/close`
- **Quyền:** account `ACTIVE` có role `MANAGER`.
- **Request:** `{ "closedOn": "2026-12-01" }`. `closedOn` là ngày đầu tiên hộ không còn hiệu lực; chỉ hôm nay hoặc quá khứ theo `Asia/Ho_Chi_Minh`. Phải sau ngày bắt đầu mọi membership đang mở; không được cắt qua khoảng membership đã kết thúc hoặc một lần đổi chủ hộ đã lên lịch. Trường hợp này trả xung đột để người quản lý xử lý lịch sử trước.
- **Response `200`:** `HouseholdResponse` với `status = CLOSED`, `closedOn` bằng ngày đóng và các trường chủ hộ hiện tại bằng `null`. Tất cả membership đang mở kết thúc tại `closedOn` trong cùng transaction; không mở lại hộ qua BM-008.
- **Lỗi:** `400` body sai; `401/403` quyền; `404` hộ không tồn tại; `409 HOUSEHOLD_CLOSED`, `INVALID_CLOSE_DATE`, `CLOSE_CONFLICTS_HISTORY` hoặc `HOUSEHOLD_CONSTRAINT`.

Các API Residency của BM-008 chưa gắn hộ với căn; phần nơi ở thuộc BM-009.

## Hủy lịch chưa đến ngày hiệu lực

Chỉ account `ACTIVE` có role `MANAGER` được hủy; `GET /changes` cho phép account `ACTIVE` có role `MANAGER` hoặc `ACCOUNTANT`. Ngày hiệu lực đã ghi phải **sau hôm nay** theo `Asia/Ho_Chi_Minh`; sự kiện đã có hiệu lực hoặc đã hủy không được hủy lần nữa. Hủy giữ dấu vết người/thời điểm đặt lịch và người/thời điểm hủy trong lịch sử thay đổi. Các bản ghi vai trò được lên lịch nhưng chưa từng có hiệu lực sẽ được gỡ khỏi lịch sử membership sau khi hủy; sự kiện hủy vẫn được giữ.

- **`POST /api/v1/households/{householdId}/memberships/{membershipId}/leave/cancel`:** không có body; hủy lịch rời của MEMBER được chỉ định và khôi phục membership đang mở. Nếu Person đã có một khoảng membership khác giao với khoảng được khôi phục, trả `409 CANCELLATION_CONFLICTS_MEMBERSHIP`.
- **`POST /api/v1/households/{householdId}/changes/{changeId}/cancel`:** không có body; hủy sự kiện `HEAD_TRANSFER` được trả ngay khi đổi chủ hộ hoặc trong `GET /changes`. `changeId` không thuộc hộ trả `404`; sự kiện không phải đổi chủ hộ hoặc đã hủy trả `409 CANCELLATION_NOT_SCHEDULED`. Chỉ hủy lần đổi **cuối cùng** nếu có nhiều lần đổi đã đặt; các thay đổi phụ thuộc (ví dụ lịch rời của chủ cũ sau ngày đổi) phải được hủy trước. Hệ thống khôi phục hai membership gốc trong một transaction.
- **`GET /api/v1/households/{householdId}/changes?page=0&size=20`:** lịch sử đặt/hủy lịch, sắp theo `recordedAt`, `changeId` tăng dần; `page` từ 0, `size` từ 1 đến 100. Response `200` là trang `items` cùng `page`, `size`, `totalElements`, `totalPages`. Mỗi item gồm `changeId`, `householdId`, `type` (`LEAVE`/`HEAD_TRANSFER`), `effectiveOn`, `sourceMembershipId`, `targetMembershipId`, `sourcePersonId`, `targetPersonId` (hai trường target là `null` cho LEAVE), `recordedByAccountId`, `recordedAt`, `cancelledByAccountId`, `cancelledAt` (hai trường cuối `null` nếu chưa hủy). Hộ không tồn tại trả `404`; `page`/`size` ngoài giới hạn trả `422 INVALID_PAGE`; chưa xác thực/không đủ quyền trả `401/403`.

Hai API hủy trả `200` với item lịch sử vừa hủy. `400` nếu request sai định dạng; `401/403` theo quyền; `404` nếu hộ, membership hoặc change không thuộc hộ; `409 HOUSEHOLD_CLOSED`, `CANCELLATION_NOT_SCHEDULED`, `CANCELLATION_ALREADY_EFFECTIVE`, `CANCELLATION_DEPENDENCY`, `CANCELLATION_CONFLICTS_MEMBERSHIP` hoặc `HOUSEHOLD_CONSTRAINT` theo tình huống. Chỉ hủy lịch được tạo qua API BM-008 có đủ sự kiện lịch sử trong `household_change`.

## BM-009 — Căn ở chính của hộ

Các API ghi (`POST`) dưới đây chỉ dành cho account `ACTIVE` có role `MANAGER`; các API đọc (`GET`) cho phép account `ACTIVE` có role `MANAGER` hoặc `ACCOUNTANT`. Actor lấy từ token. Cư trú là quan hệ giữa **hộ** và **căn**, không suy ra từ sở hữu hay từng account. Chỉ căn `APARTMENT`/`PENTHOUSE` đang `ACTIVE` được nhận hộ; `KIOSK` bị từ chối. Một hộ tối đa một căn ở chính và một căn tối đa một hộ chính tại mỗi ngày. Khoảng ngày là `[validFrom, validTo)`, `validTo = null` nghĩa là chưa có ngày rời. Ngày hiệu lực có thể ở quá khứ hoặc tương lai. Ngày nhận căn không được trước ngày bắt đầu chủ hộ đầu tiên; bằng ngày đó được phép. Hộ `CLOSED` không nhận thay đổi mới.

### Nhận căn, chuyển căn, rời căn

| Method/path | Request | Thành công | Điều kiện chính |
|---|---|---|---|
| `POST /api/v1/households/{householdId}/occupancies` | `{ "unitId": 7, "validFrom": "2026-12-01" }` | `201`, `OccupancyResponse` | Ghi nhận căn đầu tiên hoặc nhận lại căn sau lần rời trước; không được chồng lấn lịch hộ hoặc căn từ ngày bắt đầu. |
| `POST /api/v1/households/{householdId}/occupancies/transfer` | `{ "unitId": 8, "transferDate": "2027-01-01" }` | `200`, `OccupancyResponse` của căn mới | Chuyển từ quan hệ đang mở, sang căn khác. `transferDate` phải sau `validFrom` của căn cũ. Đóng khoảng cũ tại ngày chuyển, mở khoảng mới cùng ngày trong một transaction. |
| `POST /api/v1/households/{householdId}/occupancies/{occupancyId}/leave` | `{ "validTo": "2027-02-01" }` | `200`, `OccupancyResponse` đã kết thúc | Chỉ kết thúc quan hệ đang mở của đúng hộ; `validTo` phải sau `validFrom`. |

`OccupancyResponse` gồm `occupancyId`, `householdId`, `unitId`, `validFrom`, `validTo`, `recordedByAccountId`, `recordedAt`. Tra mã căn hiện tại qua Property API bằng `unitId`. Chẳng hạn:

```json
{
  "occupancyId": 15,
  "householdId": 3,
  "unitId": 7,
  "validFrom": "2026-12-01",
  "validTo": null,
  "recordedByAccountId": 2,
  "recordedAt": "2026-11-12T08:00:00Z"
}
```

Mỗi lệnh nhận căn tạo một khoảng đang mở. Vì vậy, muốn nhập một chuỗi biến động cũ phải nhập theo thứ tự ngày; lệnh chuyển/rời tiếp theo đóng khoảng trước. Không ghi đè khoảng đã kết thúc. Nếu có lịch tương lai sai, dùng API hủy dưới đây trước khi đặt lịch thay thế. Căn ở chính không đổi owner hay đại diện chịu phí.

### Tra cứu lịch sử

- `GET /api/v1/households/{householdId}/occupancies?effectiveOn=YYYY-MM-DD&page=0&size=20`: trả trang `items`, `page`, `size`, `totalElements`, `totalPages`, sắp theo `validFrom`, `occupancyId` tăng dần. Không truyền `effectiveOn` thì trả toàn lịch sử; có ngày thì chỉ khoảng có hiệu lực ngày đó (0 hoặc 1 phần tử).
- `GET /api/v1/units/{unitId}/occupancies?effectiveOn=YYYY-MM-DD&page=0&size=20`: cùng response và thứ tự cho lịch sử hộ ở căn. Xem lịch sử của căn `DRAFT` cũng được, thường trả rỗng.
- `GET /api/v1/households/{householdId}/occupancy-changes?page=0&size=20`: trả trang sự kiện nhận/chuyển/rời theo `recordedAt`, `changeId`. Mỗi item có `changeId`, `householdId`, `type` (`MOVE_IN`, `TRANSFER`, `LEAVE`), `effectiveOn`, `sourceOccupancyId`, `targetOccupancyId`, `recordedByAccountId`, `recordedAt`, `cancelledByAccountId`, `cancelledAt`. ID của khoảng bị hủy có thể không còn trong danh sách cư trú, nhưng sự kiện vẫn lưu.

Mọi trang mặc định `page=0`, `size=20`; `page >= 0`, `1 <= size <= 100`. Mã `422 INVALID_PAGE` nếu ngoài giới hạn. Hộ/căn không tồn tại trả `404`; tài khoản không đủ quyền trả `401/403`.

### Hủy lịch chưa hiệu lực

- `POST /api/v1/households/{householdId}/occupancy-changes/{changeId}/cancel`, không có body; trả `200` với sự kiện sau khi hủy.
- Chỉ hủy nếu `effectiveOn` **sau hôm nay** tại `Asia/Ho_Chi_Minh`, hộ còn `ACTIVE`, sự kiện chưa bị hủy và chưa có biến động phụ thuộc. Hủy `MOVE_IN` xóa khoảng chưa từng hiệu lực; hủy `TRANSFER` xóa khoảng căn mới và khôi phục khoảng căn cũ; hủy `LEAVE` khôi phục khoảng căn cũ. Giữ `recordedByAccountId`/`recordedAt`, thêm người/thời điểm hủy. Kiểm tra lại xung đột hộ/căn khi khôi phục.
- Nếu lịch đã hiệu lực, đã hủy, hoặc có thay đổi phụ thuộc, trả `409 CANCELLATION_ALREADY_EFFECTIVE`, `CANCELLATION_NOT_SCHEDULED`, hoặc `CANCELLATION_DEPENDENCY`; xung đột khi khôi phục trả `409 OCCUPANCY_OVERLAP`.

### Lỗi thao tác ghi

Body sai định dạng/validation: `400`; thiếu auth: `401`; sai quyền: `403`; hộ/căn/khoảng/sự kiện không tồn tại hoặc không thuộc hộ: `404`. Xung đột nghiệp vụ trả `409` với mã `HOUSEHOLD_CLOSED`, `UNIT_NOT_RESIDENTIAL_ACTIVE`, `OCCUPANCY_BEFORE_HEAD`, `HOUSEHOLD_OCCUPANCY_OVERLAP`, `UNIT_OCCUPANCY_OVERLAP`, `OCCUPANCY_NOT_OPEN`, `INVALID_OCCUPANCY_DATE`, `SAME_UNIT`, hoặc `OCCUPANCY_CONSTRAINT` theo tình huống. Đóng hộ khi còn bất kỳ khoảng cư trú kéo dài qua ngày đóng trả `409 HOUSEHOLD_STILL_OCCUPIED`; cần rời căn trước. Các thao tác ghi được khóa và commit nguyên tử, không tạo lịch sử nửa chừng.
