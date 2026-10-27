package com.finders.domain.chat;

import com.finders.common.enums.ChatPostType;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
@RequiredArgsConstructor
public class ChatPostLookup {
    private final FoundItemRepository foundItems;
    private final LostItemRepository lostItems;

    public record PostInfo(Long ownerId, String title) {}
    public record Key(ChatPostType type, Long id) {}

    public PostInfo require(ChatPostType type, Long id) {
        if (type == null || id == null || id < 1)
            throw new IllegalArgumentException("유효한 postType과 postId가 필요합니다.");
        return switch (type) {
            case FOUND -> foundItems.findById(id)
                    .map(post -> new PostInfo(post.getUser().getId(), post.getTitle()))
                    .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 습득물 게시물입니다."));
            case LOST -> lostItems.findById(id)
                    .map(post -> new PostInfo(post.getUser().getId(), post.getTitle()))
                    .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 분실물 게시물입니다."));
        };
    }

    // At most two post queries per list page, rather than one query per room.
    public Map<Key, String> titles(List<ChatRoom> rooms) {
        Map<Key, String> result = new HashMap<>();
        var foundIds = rooms.stream().filter(r -> r.getPostType() == ChatPostType.FOUND)
                .map(ChatRoom::getPostId).distinct().toList();
        var lostIds = rooms.stream().filter(r -> r.getPostType() == ChatPostType.LOST)
                .map(ChatRoom::getPostId).distinct().toList();
        if (!foundIds.isEmpty()) foundItems.findAllById(foundIds)
                .forEach(p -> result.put(new Key(ChatPostType.FOUND, p.getId()), p.getTitle()));
        if (!lostIds.isEmpty()) lostItems.findAllById(lostIds)
                .forEach(p -> result.put(new Key(ChatPostType.LOST, p.getId()), p.getTitle()));
        return result;
    }
}
