package com.finders.domain.user.service;

import com.finders.domain.chat.ChatSubscriptionRevoked;
import com.finders.domain.push.repository.PushDeviceRepository;
import com.finders.domain.user.repository.UserRepository;
import com.finders.domain.user.domain.WithdrawalCleanup;
import com.finders.domain.user.repository.WithdrawalCleanupRepository;
import com.finders.domain.lostitem.repository.*;
import com.finders.domain.founditem.repository.*;
import com.finders.domain.block.UserBlockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserWithdrawalService {
    private final UserRepository userRepository;
    private final PushDeviceRepository pushDeviceRepository;
    private final LostItemRepository lostItems;
    private final FoundItemRepository foundItems;
    private final LostItemCommentRepository lostComments;
    private final FoundItemCommentRepository foundComments;
    private final UserBlockRepository blocks;
    private final WithdrawalCleanupRepository cleanup;
    private final ApplicationEventPublisher events;

    @Transactional
    public void withdraw(Long userId) {
        // ID로 잠가 재가입한 다른 계정을 지우거나 관리자 처리와 경합하지 않는다.
        var user = userRepository.findByIdForModeration(userId).orElse(null);
        if (user == null) return;
        lostComments.deleteByUser_Id(userId);
        foundComments.deleteByUser_Id(userId);
        for (var item : lostItems.findAllByUser_Id(userId)) {
            lostComments.deleteByLostItemId(item.getId());
            cleanup.save(WithdrawalCleanup.item("LOST", item.getId(), item.getImageUrl()));
            lostItems.delete(item);
        }
        for (var item : foundItems.findAllByUser_Id(userId)) {
            foundComments.deleteByFoundItemId(item.getId());
            cleanup.save(WithdrawalCleanup.item("FOUND", item.getId(), item.getImageUrl()));
            foundItems.delete(item);
        }
        lostItems.flush();
        foundItems.flush();
        blocks.deleteByBlockerIdOrBlockedId(userId, userId);
        pushDeviceRepository.deleteAllByUser_Id(userId);
        pushDeviceRepository.flush();
        // DB 커밋 후 외부 저장소를 정리한다. 장애 시에도 탈퇴를 막지 않고 재시도한다.
        cleanup.save(WithdrawalCleanup.account(userId));
        userRepository.delete(user);
        userRepository.flush();
        events.publishEvent(new ChatSubscriptionRevoked(user.getEmail(), null));
    }
}
