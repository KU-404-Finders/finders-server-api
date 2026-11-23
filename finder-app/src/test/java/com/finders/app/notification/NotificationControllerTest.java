package com.finders.app.notification;

import com.finders.app.common.exception.GlobalExceptionHandler;
import com.finders.common.enums.PostType;
import java.time.Instant;
import com.finders.domain.chat.ChatService;
import com.finders.domain.notification.NotificationInbox;
import com.finders.domain.notification.NotificationPreferences;
import com.finders.domain.notification.NotificationSettingsStore;
import com.finders.domain.user.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class NotificationControllerTest {
    private final ChatService chats = mock(ChatService.class);
    private final NotificationInbox inbox = mock(NotificationInbox.class);
    private final NotificationSettingsStore settings = mock(NotificationSettingsStore.class);
    private final UsernamePasswordAuthenticationToken auth =
            new UsernamePasswordAuthenticationToken("alice", null, List.of());
    private final org.springframework.test.web.servlet.MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new NotificationController(chats, inbox, settings))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @BeforeEach void user() {
        var user = mock(User.class);
        when(user.getId()).thenReturn(7L);
        when(chats.requireUser("alice")).thenReturn(user);
    }

    @Test void inboxUsesAuthenticatedOwnerAndReturnsSnapshot() throws Exception {
        when(inbox.page(7L, null, null, 20)).thenReturn(new NotificationInbox.Page(List.of(), 42L, null));
        mvc.perform(get("/api/v1/notifications").principal(auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.snapshotSequence").value(42));
        var id = UUID.randomUUID();
        mvc.perform(patch("/api/v1/notifications/{id}/read", id).principal(auth))
                .andExpect(status().isNotFound());
        verify(inbox).readOne(7L, id);
    }

    @Test void commentInboxSerializesPostTargetWithoutFakeChatIds() throws Exception {
        UUID id = UUID.randomUUID();
        var item = new NotificationInbox.Item(id, "COMMENT", null, null, "new comment", "hello",
                42L, Instant.parse("2026-11-18T00:00:00Z"), null, 1,
                PostType.FOUND, 12L, 34L, null, null);
        when(inbox.page(7L, null, null, 20))
                .thenReturn(new NotificationInbox.Page(List.of(item), 42L, null));
        mvc.perform(get("/api/v1/notifications").principal(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].type").value("COMMENT"))
                .andExpect(jsonPath("$.data.items[0].postType").value("FOUND"))
                .andExpect(jsonPath("$.data.items[0].postId").value(12))
                .andExpect(jsonPath("$.data.items[0].commentId").value(34))
                .andExpect(jsonPath("$.data.items[0].roomId").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].messageId").doesNotExist());
        when(inbox.readOne(7L, id)).thenReturn(true);
        mvc.perform(patch("/api/v1/notifications/{id}/read", id).principal(auth))
                .andExpect(status().isOk());
        verify(inbox).readOne(7L, id);
    }

    @Test void targetReadRequiresAndUsesSnapshotBoundary() throws Exception {
        mvc.perform(patch("/api/v1/notifications/read-target").principal(auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"roomId\":10}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(inbox);
        mvc.perform(patch("/api/v1/notifications/read-target").principal(auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"roomId\":10,\"throughSequence\":42}"))
                .andExpect(status().isOk());
        verify(inbox).readThrough(7L, 10L, 42L);
    }

    @Test void settingsPatchDeserializesLocalTimes() throws Exception {
        var patch = new NotificationPreferences.Patch(null, null, null, null,
                new NotificationPreferences.QuietPatch(true, LocalTime.of(23, 0), null, "Asia/Seoul"));
        when(settings.patch(7L, patch)).thenReturn(NotificationPreferences.DEFAULTS);
        mvc.perform(patch("/api/v1/users/me/notification-settings").principal(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quietHours\":{\"enabled\":true,\"start\":\"23:00\",\"timeZone\":\"Asia/Seoul\"}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.similarityThreshold").value(0.5));
        verify(settings).patch(7L, patch);
    }
}
