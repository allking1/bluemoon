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
  "createdAt": "2026-11-11T08:00:00Z"
}
```

- **Lỗi:** `400` khi body sai định dạng/validation; `401` khi chưa xác thực; `403` khi account không ACTIVE hoặc thiếu `MANAGER`; `404` khi Person không tồn tại; `409 HOUSEHOLD_CODE_EXISTS` khi mã hộ đã có; `409 PERSON_MEMBERSHIP_OVERLAP` khi Person đã thuộc một hộ ở khoảng chồng lấn; `409 HOUSEHOLD_CONSTRAINT` nếu constraint DB phát hiện xung đột đồng thời hoặc tham chiếu thay đổi trong lúc ghi.
- **Tính nguyên tử:** hộ và membership `HEAD` được lưu trong cùng transaction; nếu một bước lỗi thì cả hai không được giữ lại.

API này chưa gắn hộ với căn, thêm thành viên hoặc đổi chủ hộ. Những hành vi đó cần contract riêng sau khi O-07 và phạm vi BM-009 được refine.
