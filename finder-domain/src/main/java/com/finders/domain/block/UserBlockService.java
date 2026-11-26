package com.finders.domain.block;

import com.finders.common.dto.report.BlockResponse;
import com.finders.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.data.domain.PageRequest;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserBlockService {
    private final UserBlockRepository blocks;
    private final UserRepository users;

    private Long actor(String email) {
        return users.findByEmail(email).orElseThrow(() -> new AccessDeniedException("활성 회원이 아닙니다.")).getId();
    }
    @Transactional
    public BlockResponse block(String email, Long target) {
        Long id = actor(email);
        if (target == null || target < 1 || target.equals(id))
            throw new IllegalArgumentException("다른 회원의 유효한 ID가 필요합니다.");
        var targetUser = users.findById(target)
                .orElseThrow(() -> new IllegalArgumentException("다른 회원의 유효한 ID가 필요합니다."));
        users.findByIdForModeration(id).orElseThrow(() -> new AccessDeniedException("활성 회원이 아닙니다."));
        var saved = blocks.findByBlockerIdAndBlockedId(id, target).orElseGet(() -> blocks.save(new UserBlock(id, target)));
        return new BlockResponse(saved.getBlockedId(), saved.getCreatedAt(), targetUser.getName());
    }
    @Transactional
    public void unblock(String email, Long target) {
        Long id = actor(email);
        if (target == null || target < 1 || target.equals(id)) throw new IllegalArgumentException("유효한 차단 대상이 필요합니다.");
        users.findByIdForModeration(id).orElseThrow(() -> new AccessDeniedException("활성 회원이 아닙니다."));
        blocks.deleteByBlockerIdAndBlockedId(id, target);
    }
    public List<BlockResponse> mine(String email, int page) {
        if (page < 0) throw new IllegalArgumentException("page는 0 이상이어야 합니다.");
        var pageBlocks = blocks.findByBlockerIdOrderByIdDesc(actor(email), PageRequest.of(page, 50)).getContent();
        if (pageBlocks.isEmpty()) return List.of();
        var targetIds = pageBlocks.stream().map(UserBlock::getBlockedId).distinct().toList();
        Map<Long, String> names = new HashMap<>();
        users.findAllById(targetIds).forEach(user -> names.put(user.getId(), user.getName()));
        return pageBlocks.stream()
                .map(block -> new BlockResponse(block.getBlockedId(), block.getCreatedAt(),
                        names.getOrDefault(block.getBlockedId(), "탈퇴한 사용자")))
                .toList();
    }
    public List<Long> blockedIds(String email) {
        return email == null ? List.of() : blocks.findBlockedIds(actor(email));
    }
    public void requireCommunicationAllowed(Long a, Long b) {
        if (blocks.existsBetween(a, b)) throw new AccessDeniedException("차단 관계에서는 채팅할 수 없습니다.");
    }
}
