package com.project.bluemoon.identity.api;

/**
 * Sự kiện phát ra sau khi người dùng gửi yêu cầu xác minh cư dân mới.
 */
public record VerificationSubmittedEvent(
        long requestId,
        long accountId,
        String claimedFullName
) {}
