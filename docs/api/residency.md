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

- **Quyền:** account `ACTIVE` có role `MANAGER` cho cả hai API; quyền lấy từ access token.
- **`GET /api/v1/households/{householdId}`:** trả `200` với cấu trúc `HouseholdResponse` như khi tạo hộ. Các trường `headMembershipId`, `headPersonId`, `validFrom` mô tả HEAD có hiệu lực hôm nay theo `Asia/Ho_Chi_Minh`; nếu hộ chưa bắt đầu, trả HEAD sắp có hiệu lực đầu tiên. `closedOn` là `null` khi ACTIVE; hộ CLOSED từ dữ liệu V6 cũ có thể chưa biết ngày đóng nên cũng là `null`. `404` nếu không có hộ.
- **`GET /api/v1/households/{householdId}/memberships?page=0&size=20`:** trả lịch sử membership của hộ, sắp theo `validFrom` rồi `membershipId` tăng dần. `page` từ 0, `size` từ 1 đến 100; mặc định 20. Response `200`:

```json
{
  "items": [
    {
      "membershipId": 12,
      "householdId": 7,
      "personId": 15,
      "role": "HEAD",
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

Danh sách chỉ trả ID Person, không nhân bản hồ sơ Identity. Hộ không tồn tại trả `404`; `page`/`size` ngoài giới hạn trả `422 INVALID_PAGE`. Cả hai API trả `401` khi chưa xác thực và `403` khi account không ACTIVE hoặc thiếu `MANAGER`.

## Thêm thành viên vào hộ

- **Method/path:** `POST /api/v1/households/{householdId}/memberships`
- **Quyền:** account `ACTIVE` có role `MANAGER`; actor và role `MEMBER` do server xác định.
- **Request:**

```json
{
  "personId": 18,
  "validFrom": "2026-12-01"
}
```

`personId` phải dương và tham chiếu Person hiện có. `validFrom` được phép là ngày quá khứ hoặc tương lai, nhưng không được trước `validFrom` của chủ hộ đầu tiên; bằng ngày chủ hộ được phép. API tạo membership `MEMBER` đang mở (`validTo = null`). Hộ phải ở trạng thái `ACTIVE` và có chủ hộ đang mở. Một Person không được có khoảng membership hộ chính chồng lấn; không thể thêm lại chính chủ hộ như một thành viên. Trường quan hệ với chủ hộ chưa được đưa vào API trong lát cắt này.

- **Response `201 Created`:** một `MembershipResponse` như phần tử trong danh sách phía trên, với `role = MEMBER`.
- **Lỗi:** `400` khi body sai định dạng/validation; `401/403` theo quyền; `404` khi hộ hoặc Person không tồn tại; `409 HOUSEHOLD_CLOSED` khi hộ đã đóng; `409 HOUSEHOLD_HEAD_MISSING` khi hộ không có chủ hộ đang mở; `409 MEMBER_BEFORE_HEAD` khi ngày bắt đầu thành viên trước ngày chủ hộ; `409 PERSON_MEMBERSHIP_OVERLAP` khi Person đã có quan hệ hộ chính chồng lấn; `409 HOUSEHOLD_CONSTRAINT` khi DB phát hiện xung đột đồng thời.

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
- **Response `200`:** `HouseholdResponse` sau khi đổi. Giao dịch kết thúc hai membership cũ tại `transferDate`, tạo HEAD mới và MEMBER mới cho chủ cũ từ cùng ngày; lịch sử vai trò được giữ nguyên. `GET` hộ cho biết chủ hộ có hiệu lực **hôm nay** theo `Asia/Ho_Chi_Minh`; nếu hộ chưa đến ngày bắt đầu thì trả chủ hộ sắp có hiệu lực đầu tiên. Các thay đổi đã lên lịch nằm trong lịch sử membership.
- **Lỗi:** `400` body sai; `401/403` quyền; `404` hộ hoặc membership mới không thuộc hộ; `409 HOUSEHOLD_CLOSED`, `HOUSEHOLD_HEAD_MISSING`, `NEW_HEAD_NOT_MEMBER`, `INVALID_TRANSFER_DATE`, hoặc `HOUSEHOLD_CONSTRAINT` khi ràng buộc DB xung đột.

## Đóng hộ

- **Method/path:** `POST /api/v1/households/{householdId}/close`
- **Quyền:** account `ACTIVE` có role `MANAGER`.
- **Request:** `{ "closedOn": "2026-12-01" }`. `closedOn` là ngày đầu tiên hộ không còn hiệu lực; chỉ hôm nay hoặc quá khứ theo `Asia/Ho_Chi_Minh`. Phải sau ngày bắt đầu mọi membership đang mở; không được cắt qua khoảng membership đã kết thúc hoặc một lần đổi chủ hộ đã lên lịch. Trường hợp này trả xung đột để người quản lý xử lý lịch sử trước.
- **Response `200`:** `HouseholdResponse` với `status = CLOSED`, `closedOn` bằng ngày đóng và các trường chủ hộ hiện tại bằng `null`. Tất cả membership đang mở kết thúc tại `closedOn` trong cùng transaction; không mở lại hộ qua BM-008.
- **Lỗi:** `400` body sai; `401/403` quyền; `404` hộ không tồn tại; `409 HOUSEHOLD_CLOSED`, `INVALID_CLOSE_DATE`, `CLOSE_CONFLICTS_HISTORY` hoặc `HOUSEHOLD_CONSTRAINT`.

Các API Residency của BM-008 chưa gắn hộ với căn; phần nơi ở thuộc BM-009.
