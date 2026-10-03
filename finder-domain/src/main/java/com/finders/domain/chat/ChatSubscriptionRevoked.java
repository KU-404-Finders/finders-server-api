package com.finders.domain.chat;

/** A null roomId revokes every session for a withdrawn account. */
public record ChatSubscriptionRevoked(String email, Long roomId) {}
