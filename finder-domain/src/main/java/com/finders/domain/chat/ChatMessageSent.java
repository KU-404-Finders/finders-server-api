package com.finders.domain.chat;

/**
 * 새 채팅 메시지가 저장됐음을 알리는 내부 이벤트.
 * 발송 처리는 DB 커밋 이후에 수행한다.
 */
public record ChatMessageSent(
        Long messageId,
        Long roomId,
        Long senderId,
        Long recipientId,
        String content
) {
}
