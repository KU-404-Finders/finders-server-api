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
import com.finders.common.enums.ChatPostType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;

@Controller
@RequiredArgsConstructor
@io.swagger.v3.oas.annotations.tags.Tag(name = "Chat", description = "게시물별 1:1 채팅방·대화 이력·읽음 처리")
@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = com.finders.app.common.doc.OpenApiConstants.JWT_SCHEME)
public class ChatController {
    private final ChatService chats;
    private final SimpMessagingTemplate broker;

    public record CreateRoom(
            @Schema(description = "상대 회원 ID", example = "2") @NotNull @Positive Long recipientId,
            @Schema(description = "게시물 종류: LOST=분실물, FOUND=습득물. postId와 함께 전달. 둘 다 생략 시 구버전 일반 채팅", example = "FOUND") ChatPostType postType,
            @Schema(description = "해당 종류의 게시물 ID. postType과 함께 전달", example = "10") @Positive Long postId) {}
    public record SendMessage(@NotBlank @Size(max = 2000) String content) {}
    public record ReadRequest(@NotNull @Positive Long lastReadMessageId) {}

    @PostMapping("/api/v1/chat/rooms")
    @Operation(summary = "게시물별 채팅방 생성 또는 재입장",
            description = "같은 게시물 종류·ID와 같은 두 회원이면 기존 방을 반환합니다. 게시물 작성자가 참여자여야 합니다. "
                    + "기존 Android의 recipientId 단독 요청은 게시물 없는 일반 방을 재사용합니다. postType/postId는 둘 다 전달하거나 둘 다 생략해야 합니다.")
    @ResponseBody
    public ApiResponse<ChatService.RoomView> create(Principal principal, @Valid @RequestBody CreateRoom request) {
        return ApiResponse.success(chats.create(principal.getName(), request.recipientId(), request.postType(), request.postId()),
                "게시물 채팅방 생성 또는 재입장");
    }

    @GetMapping("/api/v1/chat/rooms")
    @Operation(summary = "내 채팅방 목록", description = "게시물 제목을 roomName으로 반환합니다. "
            + "postType/postId 및 마지막 메시지·발신자·시각을 포함하며 최신 대화순입니다. 메시지가 없으면 마지막 메시지 필드는 null입니다.")
    @ResponseBody
    public ApiResponse<List<ChatService.RoomView>> list(Principal principal,
                                                      @RequestParam(defaultValue = "0") int page) {
        return ApiResponse.success(chats.list(principal.getName(), page), "채팅방 목록");
    }

    @GetMapping("/api/v1/chat/rooms/{roomId}")
    @Operation(summary = "채팅방 단건 조회", description = "참여자만 조회 가능. 게시물 제목·상대 이름·본인의 미읽음 개수를 반환하며 읽음 처리나 재입장은 수행하지 않습니다.")
    @ResponseBody
    public ApiResponse<ChatService.RoomView> detail(Principal principal, @PathVariable Long roomId) {
        return ApiResponse.success(chats.detail(roomId, principal.getName()), "채팅방 상세");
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
