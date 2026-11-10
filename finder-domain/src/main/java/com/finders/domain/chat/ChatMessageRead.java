package com.finders.domain.chat;

public record ChatMessageRead(Long roomId, Long readerId, Long throughMessageId) {}
