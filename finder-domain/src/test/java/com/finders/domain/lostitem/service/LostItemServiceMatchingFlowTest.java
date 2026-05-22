package com.finders.domain.lostitem.service;

import com.finders.common.dto.lostitem.LostItemCreateRequest;
import com.finders.common.dto.lostitem.LostItemIndoorRequest;
import com.finders.common.dto.lostitem.LostItemResponse;
import com.finders.common.dto.match.LostItemMatchesResult;
import com.finders.common.enums.MatchResultStatus;
import com.finders.domain.campus.CampusLocationValidator;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.match.event.LostItemRegisteredEvent;
import com.finders.domain.match.service.ItemMatchJobService;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.domain.UserRole;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.storage.ObjectStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LostItemServiceMatchingFlowTest {

    @Mock
    private LostItemRepository lostItemRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CampusLocationValidator campusLocationValidator;

    @Mock
    private ObjectStorageService objectStorageService;

    @Mock
    private ItemMatchJobService itemMatchJobService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private LostItemService lostItemService;

    @Test
    void create_publishesRegisteredEvent() {
        User user = user();
        LostItemCreateRequest request = lostItemCreateRequest();

        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(lostItemRepository.save(any(LostItem.class))).thenAnswer(invocation -> {
            LostItem item = invocation.getArgument(0);
            ReflectionTestUtils.setField(item, "id", 20L);
            return item;
        });

        LostItemResponse response = lostItemService.create(user.getEmail(), request, null);

        assertThat(response.getTitle()).isEqualTo("검은 지갑 분실");
        ArgumentCaptor<LostItemRegisteredEvent> captor = ArgumentCaptor.forClass(LostItemRegisteredEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().lostItemId()).isEqualTo(20L);
    }

    @Test
    void getMatches_delegatesToMatchJobService() {
        LostItemMatchesResult expected = LostItemMatchesResult.completed(List.of());
        when(itemMatchJobService.getLostItemMatchesResult(1L)).thenReturn(expected);

        LostItemMatchesResult result = lostItemService.getMatches(1L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.COMPLETED);
    }

    private LostItemCreateRequest lostItemCreateRequest() {
        LostItemIndoorRequest indoor = new LostItemIndoorRequest();
        ReflectionTestUtils.setField(indoor, "buildingName", "행정관");
        ReflectionTestUtils.setField(indoor, "floor", 1);

        LostItemCreateRequest request = new LostItemCreateRequest();
        ReflectionTestUtils.setField(request, "title", "검은 지갑 분실");
        ReflectionTestUtils.setField(request, "kind", "지갑");
        ReflectionTestUtils.setField(request, "content", "행정관 근처에서 지갑을 잃어버렸습니다.");
        ReflectionTestUtils.setField(request, "indoorSpots", List.of(indoor));
        ReflectionTestUtils.setField(request, "outdoorPoints", List.of());
        return request;
    }

    private User user() {
        return User.builder()
                .email("user@example.com")
                .password("password")
                .name("사용자")
                .role(UserRole.USER)
                .build();
    }
}
