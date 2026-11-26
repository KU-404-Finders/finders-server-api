package com.finders.common.dto.report;

import java.time.Instant;

public record BlockResponse(Long blockedUserId, Instant createdAt, String blockedUserName) {}
