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
    public record ReadRequest(@NotNull @Positive Long lastReadMessageId) {}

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

    @DeleteMapping("/api/v1/chat/rooms/{roomId}/membership")
    @ResponseBody
    public ApiResponse<Void> leave(Principal principal, @PathVariable Long roomId) {
        chats.leave(roomId, principal.getName());
        return ApiResponse.success(null, "내 채팅 목록에서 숨겼습니다. 새 메시지가 오면 다시 표시됩니다.");
    }

    @GetMapping("/api/v1/chat/rooms/{roomId}/messages")
    @ResponseBody
    public ApiResponse<List<ChatService.MessageView>> history(Principal principal, @PathVariable Long roomId,
            @RequestParam(required = false) Long beforeId, @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.success(chats.history(roomId, principal.getName(), beforeId, size), "대화 내역");
    }

    @GetMapping("/api/v1/chat/rooms/{roomId}/read")
    @ResponseBody
    public ApiResponse<ChatService.ReadStateView> readState(Principal principal, @PathVariable Long roomId) {
        return ApiResponse.success(chats.readState(roomId, principal.getName()), "읽음 상태");
    }

    @PatchMapping("/api/v1/chat/rooms/{roomId}/read")
    @ResponseBody
    public ApiResponse<ChatService.ReadReceipt> markRead(Principal principal, @PathVariable Long roomId,
                                                       @Valid @RequestBody ReadRequest request) {
        return ApiResponse.success(publishRead(roomId, principal, request), "읽음 처리");
    }

    @MessageMapping("/chat/rooms/{roomId}/read")
    public void read(Principal principal, @DestinationVariable Long roomId, @Valid ReadRequest request) {
        publishRead(roomId, principal, request);
    }

    private ChatService.ReadReceipt publishRead(Long roomId, Principal principal, ReadRequest request) {
        var receipt = chats.markRead(roomId, principal.getName(), request.lastReadMessageId());
        // Service transaction has committed; never advertise an uncommitted read cursor.
        broker.convertAndSend("/topic/chat/rooms/" + roomId + "/read", receipt);
        return receipt;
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
