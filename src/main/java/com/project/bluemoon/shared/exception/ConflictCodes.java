package com.project.bluemoon.shared.exception;

/**
 * Các mã lỗi xung đột chuẩn mức cao cho HTTP 409 Conflict.
 */
public final class ConflictCodes {

    /**
     * Xung đột do trùng lặp tài nguyên (trùng username, trùng số CCCD, trùng mã căn hộ...).
     */
    public static final String DUPLICATE_RESOURCE = "DUPLICATE_RESOURCE";

    /**
     * Xung đột do trạng thái tài nguyên không cho phép thực hiện thao tác (chưa ACTIVE, không PENDING...).
     */
    public static final String INVALID_STATE = "INVALID_STATE";

    /**
     * Xung đột phiên bản dữ liệu hoặc ghi đồng thời (optimistic locking conflict).
     */
    public static final String CONCURRENCY_CONFLICT = "CONCURRENCY_CONFLICT";

    private ConflictCodes() {}
}
