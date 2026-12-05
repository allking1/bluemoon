package com.project.bluemoon.notification.service;

/**
 * Các mã lỗi nghiệp vụ của module Notification.
 */
public final class NotificationErrors {

    public static final String NOTIFICATION_NOT_FOUND = "NOTIFICATION_NOT_FOUND";
    public static final String INVALID_PAGE = "INVALID_PAGE";
    public static final String INVALID_TARGET_SPEC = "INVALID_TARGET_SPEC";
    public static final String NOTIFICATION_ALREADY_PUBLISHED = "NOTIFICATION_ALREADY_PUBLISHED";
    public static final String NOTIFICATION_VERSION_CONFLICT = "NOTIFICATION_VERSION_CONFLICT";
    public static final String NOTIFICATION_EMPTY_RECIPIENTS = "NOTIFICATION_EMPTY_RECIPIENTS";

    private NotificationErrors() {}
}
