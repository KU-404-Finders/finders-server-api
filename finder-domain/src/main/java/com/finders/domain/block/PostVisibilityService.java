package com.finders.domain.block;

import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PostVisibilityService {
    private final UserBlockService blocks;
    private final FoundItemRepository foundItems;
    private final LostItemRepository lostItems;

    public Set<Long> hiddenFoundIds(String email, List<Long> ids) {
        if (email == null || ids.isEmpty()) return Set.of();
        var blocked = blocks.blockedIds(email);
        return blocked.isEmpty() ? Set.of() : new HashSet<>(foundItems.findHiddenPostIds(ids, blocked));
    }
    public Set<Long> hiddenLostIds(String email, List<Long> ids) {
        if (email == null || ids.isEmpty()) return Set.of();
        var blocked = blocks.blockedIds(email);
        return blocked.isEmpty() ? Set.of() : new HashSet<>(lostItems.findHiddenPostIds(ids, blocked));
    }
    public void requireVisibleAuthor(String email, Long authorId) {
        if (email != null && blocks.blockedIds(email).contains(authorId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "조회할 수 없는 게시물입니다.");
    }
}
