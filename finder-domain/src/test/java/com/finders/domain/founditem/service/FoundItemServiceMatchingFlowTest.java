package com.finders.domain.founditem.service;

import com.finders.common.dto.founditem.FoundItemCreateRequest;
import com.finders.common.dto.founditem.FoundItemLocationRequest;
import com.finders.common.dto.founditem.FoundItemResponse;
import com.finders.common.dto.match.FoundItemMatchesResult;
import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.MatchResultStatus;
import com.finders.domain.campus.CampusBuilding;
import com.finders.domain.campus.CampusBuildingRegistry;
import com.finders.domain.campus.CampusLocationValidator;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.match.event.FoundItemRegisteredEvent;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FoundItemServiceMatchingFlowTest {

    @Mock
    private FoundItemRepository foundItemRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CampusLocationValidator campusLocationValidator;

    @Mock
    private CampusBuildingRegistry campusBuildingRegistry;

    @Mock
    private FoundItemBuildingAssociationResolver buildingAssociationResolver;

    @Mock
    private ObjectStorageService objectStorageService;

    @Mock
    private ItemMatchJobService itemMatchJobService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private FoundItemService foundItemService;

    @Test
    void create_publishesRegisteredEvent() {
        User user = user();
        FoundItemCreateRequest request = foundItemCreateRequest();
        MockMultipartFile image = image();

        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(objectStorageService.upload(any(byte[].class), anyString(), anyString()))
                .thenReturn("https://example.com/found.jpg");
        when(buildingAssociationResolver.resolveIndoor("행정관"))
                .thenReturn(List.of(new CampusBuilding(1, "행정관", 1, 0, boundary())));
        when(foundItemRepository.save(any(FoundItem.class))).thenAnswer(invocation -> {
            FoundItem item = invocation.getArgument(0);
            ReflectionTestUtils.setField(item, "id", 10L);
            return item;
        });

        FoundItemResponse response = foundItemService.create(user.getEmail(), request, image);

        assertThat(response.getTitle()).isEqualTo("검은 지갑 습득");
        ArgumentCaptor<FoundItemRegisteredEvent> captor = ArgumentCaptor.forClass(FoundItemRegisteredEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().foundItemId()).isEqualTo(10L);
    }

    @Test
    void getMatches_delegatesToMatchJobService() {
        FoundItemMatchesResult expected = FoundItemMatchesResult.calculating();
        when(itemMatchJobService.getFoundItemMatchesResult(1L)).thenReturn(expected);

        FoundItemMatchesResult result = foundItemService.getMatches(1L);

        assertThat(result.getStatus()).isEqualTo(MatchResultStatus.CALCULATING);
    }

    private FoundItemCreateRequest foundItemCreateRequest() {
        FoundItemLocationRequest location = new FoundItemLocationRequest();
        ReflectionTestUtils.setField(location, "type", FoundLocationType.INDOOR);
        ReflectionTestUtils.setField(location, "buildingName", "행정관");
        ReflectionTestUtils.setField(location, "floor", 1);

        FoundItemCreateRequest request = new FoundItemCreateRequest();
        ReflectionTestUtils.setField(request, "title", "검은 지갑 습득");
        ReflectionTestUtils.setField(request, "kind", "지갑");
        ReflectionTestUtils.setField(request, "content", "행정관 1층에서 지갑을 주웠습니다.");
        ReflectionTestUtils.setField(request, "location", location);
        return request;
    }

    private MockMultipartFile image() {
        return new MockMultipartFile(
                "image",
                "wallet.jpg",
                "image/jpeg",
                "test-image".getBytes()
        );
    }

    private List<double[]> boundary() {
        return List.of(
                new double[]{127.0750, 37.5428},
                new double[]{127.0751, 37.5428},
                new double[]{127.0751, 37.5429},
                new double[]{127.0750, 37.5428}
        );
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
