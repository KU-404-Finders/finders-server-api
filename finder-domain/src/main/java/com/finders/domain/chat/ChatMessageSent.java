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
        String content,
        /** 받는 사람의 전체 미읽음 수(이 메시지 포함). iOS 앱 아이콘 배지 값으로 쓴다. */
        long recipientUnreadCount
) {
}
