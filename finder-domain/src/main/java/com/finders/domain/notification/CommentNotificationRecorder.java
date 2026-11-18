package com.finders.domain.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;

/** Joins the comment transaction so recording failures roll back the comment too. */
@RequiredArgsConstructor
public class CommentNotificationRecorder {
    private final NotificationStore store;

    @EventListener
    public void record(CommentCreated event) {
        store.appendComment(event);
    }
}
