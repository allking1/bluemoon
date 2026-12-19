package com.project.bluemoon.notification.controller;

import com.project.bluemoon.notification.dto.request.CreateNotificationRequest;
import com.project.bluemoon.notification.dto.request.UpdateNotificationRequest;
import com.project.bluemoon.notification.dto.response.NotificationManageResponse;
import com.project.bluemoon.notification.entity.NotificationCategory;
import com.project.bluemoon.notification.entity.NotificationMessageStatus;
import com.project.bluemoon.notification.entity.NotificationSourceType;
import com.project.bluemoon.notification.entity.NotificationTargetType;
import com.project.bluemoon.notification.service.NotificationManageService;
import com.project.bluemoon.shared.api.PageResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationManageController {

    private final NotificationManageService manageService;

    public NotificationManageController(NotificationManageService manageService) {
        this.manageService = manageService;
    }

    @PostMapping
    public ResponseEntity<NotificationManageResponse> create(
            @Valid @RequestBody CreateNotificationRequest request) {
        NotificationManageResponse created = manageService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/notifications/" + created.messageId())).body(created);
    }

    @GetMapping
    public ResponseEntity<PageResponse<NotificationManageResponse>> list(
            @RequestParam(required = false) NotificationMessageStatus status,
            @RequestParam(required = false) NotificationCategory category,
            @RequestParam(required = false) NotificationSourceType sourceType,
            @RequestParam(required = false) NotificationTargetType targetType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(manageService.list(status, category, sourceType, targetType, page, size));
    }

    @GetMapping("/{messageId}")
    public ResponseEntity<NotificationManageResponse> get(@PathVariable long messageId) {
        return ResponseEntity.ok(manageService.get(messageId));
    }

    @PutMapping("/{messageId}")
    public ResponseEntity<NotificationManageResponse> updateDraft(
            @PathVariable long messageId,
            @Valid @RequestBody UpdateNotificationRequest request) {
        return ResponseEntity.ok(manageService.updateDraft(messageId, request));
    }

    @PostMapping("/{messageId}/publish")
    public ResponseEntity<NotificationManageResponse> publish(@PathVariable long messageId) {
        return ResponseEntity.ok(manageService.publish(messageId));
    }

    @DeleteMapping("/{messageId}")
    public ResponseEntity<Void> deleteDraft(@PathVariable long messageId) {
        manageService.deleteDraft(messageId);
        return ResponseEntity.noContent().build();
    }
}
