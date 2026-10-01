package com.finders.app.chat;

import com.finders.common.dto.ApiResponse;
import com.finders.domain.chat.ChatService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.messaging.handler.annotation.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;
import java.security.Principal;
import java.util.List;

@Controller
@RequiredArgsConstructor
public class ChatController {
    private final ChatService chats;
    private final SimpMessagingTemplate broker;

    public record CreateRoom(@NotNull @Positive Long recipientId) {}
    public record SendMessage(@NotBlank @Size(max = 2000) String content) {}

    @PostMapping("/api/v1/chat/rooms")
    @ResponseBody
    public ApiResponse<ChatService.RoomView> create(Principal principal, @Valid @RequestBody CreateRoom request) {
        return ApiResponse.success(chats.create(principal.getName(), request.recipientId()), "채팅방 생성");
    }

    @GetMapping("/api/v1/chat/rooms")
    @ResponseBody
    public ApiResponse<List<ChatService.RoomView>> list(Principal principal,
                                                      @RequestParam(defaultValue = "0") int page) {
        return ApiResponse.success(chats.list(principal.getName(), page), "채팅방 목록");
    }

    @GetMapping("/api/v1/chat/rooms/{roomId}/messages")
    @ResponseBody
    public ApiResponse<List<ChatService.MessageView>> history(Principal principal, @PathVariable Long roomId,
            @RequestParam(required = false) Long beforeId, @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.success(chats.history(roomId, principal.getName(), beforeId, size), "대화 내역");
    }

    @MessageMapping("/chat/rooms/{roomId}/messages")
    public void send(Principal principal, @DestinationVariable Long roomId, @Valid SendMessage request) {
        // The transactional service has committed before publishing to subscribers.
        var saved = chats.send(roomId, principal.getName(), request.content());
        broker.convertAndSend("/topic/chat/rooms/" + roomId, saved);
    }

    @MessageExceptionHandler(Exception.class)
    @org.springframework.messaging.simp.annotation.SendToUser(value = "/queue/chat-errors", broadcast = false)
    public ApiResponse<Void> error(Exception exception) {
        return ApiResponse.fail("메시지를 처리할 수 없습니다. 권한과 입력값을 확인하세요.");
    }
}
