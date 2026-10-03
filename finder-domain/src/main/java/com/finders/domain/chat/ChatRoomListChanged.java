package com.finders.domain.chat;

import java.util.List;

/** Internal event; do not expose account emails to STOMP clients. */
public record ChatRoomListChanged(Long roomId, List<String> recipientEmails) {}
