package com.finders.app.notification;

import com.finders.app.common.doc.OpenApiConstants;
import com.finders.common.dto.ApiResponse;
import com.finders.domain.chat.ChatService;
import com.finders.domain.notification.NotificationInbox;
import com.finders.domain.notification.NotificationPreferences;
import com.finders.domain.notification.NotificationSettingsStore;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.DependsOn;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "notifications.enabled", havingValue = "true")
@DependsOn("notificationSchemaReady")
@Tag(name = "Notification")
@SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
public class NotificationController {
    private final ChatService chats;
    private final NotificationInbox inbox;
    private final NotificationSettingsStore settings;

    public record UnreadCount(long count) {}
    public record ReadThrough(Long throughSequence) {}
    public record ReadTarget(Long roomId, Long throughSequence) {}
    public record ReadResult(int updated) {}

    @GetMapping("/notifications")
    public ApiResponse<NotificationInbox.Page> page(Authentication auth,
            @RequestParam(value = "snapshotSequence", required = false) Long snapshot,
            @RequestParam(value = "beforeSequence", required = false) Long before,
            @RequestParam(value = "limit", defaultValue = "20") int limit) {
        return ApiResponse.success(inbox.page(userId(auth), snapshot, before, limit), "알림 조회 성공");
    }

    @GetMapping("/notifications/unread-count")
    public ApiResponse<UnreadCount> unreadCount(Authentication auth) {
        return ApiResponse.success(new UnreadCount(inbox.unreadCount(userId(auth))), "미읽음 알림 조회 성공");
    }

    @PatchMapping("/notifications/{id}/read")
    public ApiResponse<Void> readOne(Authentication auth, @PathVariable("id") UUID id) {
        if (!inbox.readOne(userId(auth), id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "알림을 찾을 수 없습니다.");
        return ApiResponse.success(null, "알림 읽음 처리 성공");
    }

    @PatchMapping("/notifications/read-all")
    public ApiResponse<ReadResult> readAll(Authentication auth, @RequestBody ReadThrough request) {
        return read(auth, null, request.throughSequence());
    }

    @PatchMapping("/notifications/read-target")
    public ApiResponse<ReadResult> readTarget(Authentication auth, @RequestBody ReadTarget request) {
        if (request.roomId() == null) throw new IllegalArgumentException("채팅방 ID가 필요합니다.");
        return read(auth, request.roomId(), request.throughSequence());
    }

    private ApiResponse<ReadResult> read(Authentication auth, Long roomId, Long through) {
        if (through == null) throw new IllegalArgumentException("읽음 처리 기준 순번이 필요합니다.");
        return ApiResponse.success(new ReadResult(inbox.readThrough(userId(auth), roomId, through)), "알림 읽음 처리 성공");
    }

    @GetMapping("/users/me/notification-settings")
    public ApiResponse<NotificationPreferences> settings(Authentication auth) {
        return ApiResponse.success(settings.get(userId(auth)), "알림 설정 조회 성공");
    }

    @PatchMapping("/users/me/notification-settings")
    public ApiResponse<NotificationPreferences> settings(Authentication auth, @RequestBody NotificationPreferences.Patch request) {
        return ApiResponse.success(settings.patch(userId(auth), request), "알림 설정 변경 성공");
    }

    private long userId(Authentication auth) {
        return chats.requireUser(auth.getName()).getId();
    }
}
