package com.stemotion.domain.notification;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Each user reads and marks only their own notifications; the service filters by recipient. */
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
@Tag(name = "Notifications", description = "In-app notifications of the signed-in user")
public class NotificationController {

    private final InAppNotificationService notifications;

    @GetMapping
    @Operation(summary = "The 30 newest notifications and the unread count")
    public ResponseEntity<InAppNotificationService.Inbox> inbox(@AuthenticationPrincipal UserDetails me) {
        return ResponseEntity.ok(notifications.inbox(me.getUsername()));
    }

    @PostMapping("/{notificationId}/read")
    @Operation(summary = "Mark one of my notifications read")
    public ResponseEntity<Void> markRead(@PathVariable String notificationId, @AuthenticationPrincipal UserDetails me) {
        notifications.markRead(notificationId, me.getUsername());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    @Operation(summary = "Mark all my notifications read")
    public ResponseEntity<Void> markAllRead(@AuthenticationPrincipal UserDetails me) {
        notifications.markAllRead(me.getUsername());
        return ResponseEntity.noContent().build();
    }
}
