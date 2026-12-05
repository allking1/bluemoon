package com.project.bluemoon.identity.api;

/**
 * Sự kiện phát ra sau khi đơn xác minh tài khoản được ADMIN phê duyệt và tài khoản chuyển sang {@code ACTIVE}.
 */
public record VerificationApprovedEvent(
        long requestId,
        long accountId
) {}
