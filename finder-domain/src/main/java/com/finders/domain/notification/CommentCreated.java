package com.finders.domain.notification;

import com.finders.common.enums.PostType;

public record CommentCreated(
        PostType postType,
        Long postId,
        Long commentId,
        Long senderId,
        Long postOwnerId,
        String content
) {
}
