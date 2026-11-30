package com.project.bluemoon.identity.dto.response;

/**
 * Mô tả quyền truy cập một view trên giao diện (đường dẫn, quyền đọc và quyền ghi).
 */
public record ViewCapability(
        String view,
        String path,
        boolean read,
        boolean write
) {
}
