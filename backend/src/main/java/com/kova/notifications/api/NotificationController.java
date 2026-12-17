package com.kova.notifications.api;

import com.kova.notifications.application.InAppNotifications;
import com.kova.notifications.application.InAppNotifications.Item;
import com.kova.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@SecurityRequirement(name = "bearer")
@Tag(name = "Notifications", description = "The bell: updates about your orders, wallet and disputes.")
class NotificationController {

    public record NotificationList(long unread, List<Item> items) {
    }

    public record UnreadCount(long unread) {
    }

    public record MarkReadRequest(@Nullable @Size(max = 100) List<UUID> ids) {
    }

    private final InAppNotifications notifications;

    NotificationController(InAppNotifications notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    @Operation(summary = "Your latest 50 notifications and the unread count.")
    NotificationList list() {
        UUID user = CurrentUser.id();
        return new NotificationList(notifications.unread(user), notifications.recent(user, 50));
    }

    @GetMapping("/unread-count")
    UnreadCount unread() {
        return new UnreadCount(notifications.unread(CurrentUser.id()));
    }

    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Mark these as read; no ids = all.")
    void markRead(@RequestBody(required = false) @Nullable MarkReadRequest request) {
        notifications.markRead(CurrentUser.id(), request == null || request.ids() == null ? List.of() : request.ids());
    }
}
