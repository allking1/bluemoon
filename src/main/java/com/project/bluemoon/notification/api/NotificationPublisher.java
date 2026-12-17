package com.project.bluemoon.notification.api;

/**
 * Contract công khai cho các module tầng trên hoặc listener gọi phát thông báo hệ thống (In-App).
 */
public interface NotificationPublisher {

    /**
     * Phát thông báo hệ thống tới tập {@code recipientAccountIds} đang {@code ACTIVE}.
     * Bỏ qua an toàn các tài khoản không hợp lệ hoặc trùng {@code dedupKey}.
     *
     * @return số lượng bản ghi hộp thư mới được tạo
     */
    int publishSystemNotification(SystemNotificationCommand command);
}
