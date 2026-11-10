package com.finders.domain.user.service;

import com.finders.common.dto.user.MyFoundItemsResponse;
import com.finders.common.dto.user.MyLostItemsResponse;
import com.finders.common.dto.user.UserMeResponse;
import com.finders.domain.founditem.service.FoundItemService;
import com.finders.domain.lostitem.service.LostItemService;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final FoundItemService foundItemService;
    private final LostItemService lostItemService;

    @Transactional(readOnly = true)
    public UserMeResponse getMyInfo(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("존재하지 않는 사용자입니다."));

        int foundItemCount = foundItemService.countByUserId(user.getId());
        int lostItemCount = lostItemService.countByUserId(user.getId());

        return UserMeResponse.builder()
                .id(user.getId())
                .role(user.getRole() == null ? "USER" : user.getRole().name())
                .admin(user.getRole() == com.finders.domain.user.domain.UserRole.ADMIN)
                .suspended(user.isSuspended())
                .email(user.getEmail())
                .name(user.getName())
                .foundItemCount(foundItemCount)
                .lostItemCount(lostItemCount)
                .build();
    }

    @Transactional(readOnly = true)
    public MyFoundItemsResponse listMyFoundItems(String email) {
        return foundItemService.listByUserEmail(email);
    }

    @Transactional(readOnly = true)
    public MyLostItemsResponse listMyLostItems(String email) {
        return lostItemService.listByUserEmail(email);
    }
}
