package com.project.bluemoon.notification.controller;

import com.project.bluemoon.notification.dto.response.MyNotificationResponse;
import com.project.bluemoon.notification.dto.response.ReadAllResponse;
import com.project.bluemoon.notification.dto.response.UnreadCountResponse;
import com.project.bluemoon.notification.entity.NotificationCategory;
import com.project.bluemoon.notification.service.NotificationInboxService;
import com.project.bluemoon.shared.api.PageResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications/my")
public class NotificationInboxController {

    private final NotificationInboxService inboxService;

    public NotificationInboxController(NotificationInboxService inboxService) {
        this.inboxService = inboxService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<MyNotificationResponse>> getMyNotifications(
            @RequestParam(required = false) Boolean unreadOnly,
            @RequestParam(required = false) NotificationCategory category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(inboxService.getMyNotifications(unreadOnly, category, page, size));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<UnreadCountResponse> getMyUnreadCount() {
        return ResponseEntity.ok(inboxService.getMyUnreadCount());
    }

    @PostMapping("/{recipientId}/read")
    public ResponseEntity<MyNotificationResponse> markAsRead(@PathVariable long recipientId) {
        return ResponseEntity.ok(inboxService.markAsRead(recipientId));
    }

    @PostMapping("/read-all")
    public ResponseEntity<ReadAllResponse> markAllAsRead() {
        return ResponseEntity.ok(inboxService.markAllAsRead());
    }
}
