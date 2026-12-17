package com.project.bluemoon.notification.api;

import com.project.bluemoon.notification.service.NotificationSystemService;
import org.springframework.stereotype.Component;

@Component
class NotificationPublisherImpl implements NotificationPublisher {

    private final NotificationSystemService systemService;

    NotificationPublisherImpl(NotificationSystemService systemService) {
        this.systemService = systemService;
    }

    @Override
    public int publishSystemNotification(SystemNotificationCommand command) {
        return systemService.publishSystemNotification(command);
    }
}
