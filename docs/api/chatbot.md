# Chatbot API — BM-023 (Trợ lý hỏi đáp quy tắc nghiệp vụ qua Gemini API)

**Trạng thái:** Implemented / Verified (V1 stateless — đã merge `main` qua PR #11, #12, #19, #21, #24). *(Lưu ý: một số nhánh/PR lịch sử từng ghi trùng mã `BM-022` với Notification; đã chuẩn hóa thành **`BM-023`** trong [backlog.md](../backlog.md)).*

**Phạm vi chức năng:**
- **BM-023 (Story — `BM-023a` Backend & `BM-023b` Web Widget):** Cung cấp endpoint hỏi đáp ngắn gọn (mặc định dưới 100 từ, cho phép linh hoạt thêm 20–30% để đảm bảo chất lượng hoặc mở rộng 300–400 từ khi người dùng yêu cầu giải thích chi tiết) chỉ trong 2 phạm vi: quy tắc nghiệp vụ chung cư BlueMoon và pháp luật Việt Nam liên quan đến đất đai, chung cư, nhà ở (Luật Nhà ở, Luật Đất đai, Luật Kinh doanh BĐS, Luật Cư trú, Quy chế quản lý sử dụng nhà chung cư). Backend nạp chỉ dẫn hệ thống tiếng Anh cùng tài liệu quy tắc Markdown nội bộ (`src/main/resources/chatbot/business-rules.md`) làm `system_instruction`, mặc định trả lời tiếng Việt (trả lời tiếng Anh nếu người dùng hỏi tiếng Anh), đi thẳng vào vấn đề không trích mã nghiệp vụ máy móc, rồi gọi **Gemini API** (tương thích gói **Free Tier**). AI có thể đưa thông tin chưa chính xác hoặc chưa cập nhật mới nhất nên giao diện và câu trả lời pháp luật luôn kèm lưu ý để người dùng kiểm chứng lại.
- **Không đổi schema DB:** V1 không tạo bảng hay Flyway migration mới (lịch sử ngắn do client giữ trong phiên và gửi kèm tối đa 6 tin nhắn gần nhất).
- **Bảo mật & Dữ liệu cá nhân:**
  - `GEMINI_API_KEY` chỉ lưu phía server qua biến môi trường, truyền qua HTTP header `x-goog-api-key` (không đưa lên URL, không ghi log, không trả về client).
  - Do gói Gemini Free Tier có thể lưu/xử lý đầu vào phía Google, Backend tự động che các chuỗi khớp định dạng CCCD/CMND, số điện thoại và email trong `message` và `history` trước khi gửi sang Gemini (`ChatInputSanitizer`), đồng thời giao diện nhắc người dùng không nhập dữ liệu định danh cá nhân. Khi vận hành chính thức, khuyến nghị dùng gói Gemini trả phí (không dùng dữ liệu để huấn luyện).

**Base URL:** `/api/v1`

**Quy ước định dạng chung cho Frontend:**
- Request/Response body dùng JSON định dạng `camelCase`.
- Thời điểm trả lời (`answeredAt`) là UTC ISO-8601 (`Instant`, ví dụ `2026-11-30T15:30:00Z`).
- Lỗi trả về theo chuẩn `ProblemDetail` (`application/problem+json`) của `GlobalExceptionHandler` dùng chung; Frontend đọc `err.errorCode ?? err.code` để dịch sang tiếng Việt, **không hiển thị `detail` thô**.

---

## 1. Mô hình Phân quyền & Bảo mật

### 1.1. Vai trò (Role) và Trạng thái tài khoản
- **Mọi tài khoản ở trạng thái `ACTIVE`** (bao gồm `USER`, `MANAGER`, `ACCOUNTANT`, `ADMIN`) đều được sử dụng chatbot.
- Tài khoản chưa đăng nhập trả `401 Unauthorized`.
- Tài khoản ở trạng thái `PENDING_VERIFICATION` hoặc `DISABLED` bị chặn (`403 Forbidden` hoặc `401 Unauthorized` nếu token đã bị vô hiệu).
- Quyền và trạng thái `ACTIVE` được kiểm tra thống nhất trong `ChatbotService` qua bean `security.CurrentAccount.requireActive()`.

### 1.2. Ma trận phân quyền theo Endpoint

| Endpoint | Method | Quyền yêu cầu | Mô tả |
|---|---|---|---|
| `/api/v1/chatbot/ask` | `POST` | Account `ACTIVE` (mọi role) | Gửi câu hỏi và nhận câu trả lời dựa trên bộ quy tắc nghiệp vụ BlueMoon |

---

## 2. BM-023 — Hỏi đáp Chatbot (`/api/v1/chatbot/ask`)

### 2.1. Gửi câu hỏi (`POST /api/v1/chatbot/ask`)
Gửi câu hỏi của người dùng kèm (tùy chọn) vài lượt hội thoại gần nhất để chatbot trả lời theo bộ quy tắc nghiệp vụ chung cư BlueMoon.

- **Method / Path:** `POST /api/v1/chatbot/ask`
- **Quyền:** Account `ACTIVE` (`Authorization: Bearer <access-token>`)
- **Request Body (`ChatAskRequest`):**
  ```json
  {
    "message": "Căn hộ đã bán và chủ nhà cho người khác thuê lại thì ai là người chịu phí?",
    "history": [
      {
        "role": "USER",
        "content": "Chủ hộ có mặc nhiên là chủ sở hữu căn hộ không?"
      },
      {
        "role": "ASSISTANT",
        "content": "Không. Trong BlueMoon, quan hệ cư trú (hộ/chủ hộ) và quan hệ sở hữu là hai khái niệm độc lập."
      }
    ]
  }
  ```

  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `message` | String | Có | `@NotBlank`, tối đa `1000` ký tự (`@Size(max = 1000)`). Tự `trim()` trước khi gửi Gemini. |
  | `history` | Array\<`ChatHistoryItem`\> | Không | Có thể `null` hoặc rỗng `[]`; tối đa `6` phần tử (`@Size(max = 6)`) để tối ưu token cho gói Gemini Free Tier. |
  | `history[].role` | Enum (`ChatRole`) | Có (nếu có item) | `@NotNull`, giá trị hợp lệ: `USER`, `ASSISTANT`. |
  | `history[].content` | String | Có (nếu có item) | `@NotBlank`, tối đa `1500` ký tự (`@Size(max = 1500)`). |

- **Response (`200 OK` - `ChatAskResponse`):**
  ```json
  {
    "answer": "Theo quy định của BlueMoon, với căn hộ đã bán thì chủ sở hữu là người chịu phí, kể cả khi chủ nhà cho người khác thuê lại. Trường hợp thuê trực tiếp từ chung cư (BUILDING_TENANT) chỉ áp dụng khi căn không có chủ sở hữu trong kỳ.",
    "model": "gemini-3-flash-preview",
    "answeredAt": "2026-11-30T15:30:00Z"
  }
  ```

  | Trường | Kiểu | Mô tả |
  |---|---|---|
  | `answer` | String | Nội dung câu trả lời từ chatbot (văn bản thuần / Markdown nhẹ). Frontend cần render an toàn, không dùng `dangerouslySetInnerHTML`. |
  | `model` | String | Tên model Gemini đã xử lý yêu cầu (ví dụ `gemini-3-flash-preview`). |
  | `answeredAt` | Instant (ISO-8601 UTC) | Thời điểm tạo câu trả lời theo `Clock` của hệ thống. |

---

## 3. Bảng mã lỗi (`ProblemDetail`)

Mọi lỗi đều đi qua `GlobalExceptionHandler` dùng chung.

| HTTP Status | `code` | `errorCode` | Khi nào xảy ra | Gợi ý hiển thị Frontend (tiếng Việt) |
|---|---|---|---|---|
| `400` | `VALIDATION_FAILED` | `VALIDATION_FAILED` | `message` trống hoặc quá 1000 ký tự; `history` quá 6 tin hoặc item thiếu `role`/`content` | Kiểm tra lại nội dung tin nhắn và độ dài cho phép. |
| `400` | `INVALID_REQUEST_BODY` | `INVALID_REQUEST_BODY` | JSON hỏng hoặc `role` không phải `USER`/`ASSISTANT` | Dữ liệu gửi lên không đúng định dạng. |
| `401` | `UNAUTHORIZED` | `UNAUTHORIZED` | Chưa đăng nhập hoặc access token hết hạn/không hợp lệ | Phiên đăng nhập hết hạn (client tự refresh hoặc quay về đăng nhập). |
| `403` | `FORBIDDEN` | `FORBIDDEN` | Tài khoản chưa `ACTIVE` (`PENDING_VERIFICATION` hoặc `DISABLED`) | Tài khoản cần được xác minh và kích hoạt trước khi dùng trợ lý. |
| `409` | `CHAT_RATE_LIMIT_EXCEEDED` | `CHAT_RATE_LIMIT_EXCEEDED` | Vượt giới hạn tần suất theo tài khoản (mặc định 6 lượt/phút) hoặc gói Gemini Free Tier trả `429` | Bạn đang hỏi quá nhanh hoặc hệ thống trợ lý tạm hết lượt miễn phí. Vui lòng thử lại sau ít phút. |
| `422` | `CHAT_SERVICE_NOT_CONFIGURED` | `CHAT_SERVICE_NOT_CONFIGURED` | Server chưa cấu hình biến môi trường `GEMINI_API_KEY` | Tính năng trợ lý chưa được cấu hình trên máy chủ. |
| `422` | `CHAT_PROVIDER_UNAVAILABLE` | `CHAT_PROVIDER_UNAVAILABLE` | Mất kết nối tới Gemini, quá thời gian chờ (timeout) hoặc Gemini trả lỗi hệ thống | Trợ lý tạm thời không phản hồi. Vui lòng thử lại sau. |
| `422` | `CHAT_EMPTY_RESPONSE` | `CHAT_EMPTY_RESPONSE` | Gemini không trả về nội dung văn bản hợp lệ (hoặc bị bộ lọc an toàn chặn) | Trợ lý chưa thể trả lời câu hỏi này. Vui lòng diễn đạt lại rõ hơn. |
| `500` | — | — | Lỗi hệ thống không mong muốn | Hệ thống đang gặp sự cố, vui lòng thử lại sau. |

> **Lưu ý:** Backend không bao giờ trả chi tiết lỗi gốc từ Google API, stack trace hay `GEMINI_API_KEY` ra response client.

---

## 4. Cấu hình môi trường & Lưu ý cho Gemini Free Tier

Cấu hình nằm dưới `bluemoon.chatbot.*` trong `src/main/resources/application.yaml`:

| Biến môi trường | Thuộc tính YAML | Mặc định | Ghi chú |
|---|---|---|---|
| `GEMINI_API_KEY` | `bluemoon.chatbot.api-key` | *(rỗng — không có giá trị bí mật mặc định)* | Bắt buộc khi gọi thật; lấy từ Google AI Studio. **Không commit lên Git.** |
| `GEMINI_MODEL` | `bluemoon.chatbot.model` | `gemini-3-flash-preview` | Model Gemini 3 khuyến nghị cho Free Tier (hoặc đổi sang `gemini-3.1-flash-lite`, `gemini-flash-latest`). |
| `GEMINI_BASE_URL` | `bluemoon.chatbot.base-url` | `https://generativelanguage.googleapis.com` | Base URL của Gemini REST API. |
| `GEMINI_TIMEOUT_SECONDS` | `bluemoon.chatbot.timeout-seconds` | `60` | Thời gian chờ tối đa mỗi lần gọi HTTP sang Gemini. |
| `GEMINI_MAX_OUTPUT_TOKENS` | `bluemoon.chatbot.max-output-tokens` | `2048` | Giới hạn token đầu ra (đủ cho câu trả lời chi tiết tiếng Việt). |
| `GEMINI_THINKING_LEVEL` | `bluemoon.chatbot.thinking-level` | `low` | Mức suy luận của Gemini 3 (`minimal`, `low`, `medium`, `high`; để rỗng nếu muốn bỏ qua). |
| `GEMINI_RATE_LIMIT_PER_MINUTE` | `bluemoon.chatbot.rate-limit-per-minute` | `6` | Giới hạn số lượt hỏi/phút cho mỗi `accountId` (in-memory). |
| `GEMINI_GLOBAL_RATE_LIMIT_PER_MINUTE` | `bluemoon.chatbot.global-rate-limit-per-minute` | `15` | Giới hạn tổng số lượt hỏi/phút toàn hệ thống để bảo vệ trần RPM chung của project Free Tier. |

### Lưu ý khi tích hợp Frontend (Giai đoạn 2)
1. Gọi API qua `apiRequest<ChatAskResponse>('/chatbot/ask', { method: 'POST', json })` trong `frontend/src/api/client.ts`.
2. Khóa nút Gửi khi request đang chạy để tránh bấm đúp gây đốt quota Free Tier.
3. Chỉ giữ tối đa `6` tin nhắn gần nhất trong `history` khi gửi kèm request; **xóa sạch lịch sử chat tạm trên giao diện khi đăng xuất** để không rò nội dung giữa các tài khoản.
4. Hiển thị câu trả lời bằng text an toàn (hoặc parser Markdown an toàn), tuyệt đối không dùng `dangerouslySetInnerHTML`.
5. Thêm khóa dịch cho toàn bộ mã lỗi ở mục 3 vào `frontend/src/i18n/locales/vi.ts` và `en.ts`.
