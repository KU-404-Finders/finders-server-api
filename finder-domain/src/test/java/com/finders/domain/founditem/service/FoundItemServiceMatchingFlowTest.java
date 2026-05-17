package com.finders.domain.founditem.service;

import com.finders.common.dto.founditem.FoundItemCreateRequest;
import com.finders.common.dto.founditem.FoundItemCreateResponse;
import com.finders.common.dto.founditem.FoundItemLocationRequest;
import com.finders.common.dto.founditem.LostItemMatchResponse;
import com.finders.common.dto.lostitem.LostItemSummaryResponse;
import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.ItemStatus;
import com.finders.domain.campus.CampusBuilding;
import com.finders.domain.campus.CampusBuildingRegistry;
import com.finders.domain.campus.CampusLocationValidator;
import com.finders.domain.campus.service.CampusLocationMatchService;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.domain.UserRole;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.storage.ObjectStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
    private LostItemRepository lostItemRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CampusLocationValidator campusLocationValidator;

    @Mock
    private CampusBuildingRegistry campusBuildingRegistry;

    @Mock
    private FoundItemBuildingAssociationResolver buildingAssociationResolver;

    @Mock
    private CampusLocationMatchService locationMatchService;

    @Mock
    private ObjectStorageService objectStorageService;

    @InjectMocks
    private FoundItemService foundItemService;

    @Test
    void create_returnsSavedFoundItemWithMatchedLostItems() {
        User user = user();
        FoundItemCreateRequest request = foundItemCreateRequest();
        MockMultipartFile image = image();
        LostItem matched = lostItem("검은 지갑 분실");

        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(objectStorageService.upload(any(byte[].class), anyString(), anyString()))
                .thenReturn("https://example.com/found.jpg");
        when(buildingAssociationResolver.resolveIndoor("행정관"))
                .thenReturn(List.of(new CampusBuilding(1, "행정관", 1, 0, boundary())));
        when(foundItemRepository.save(any(FoundItem.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(lostItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING))
                .thenReturn(List.of(matched));
        when(locationMatchService.rankLostItemsByLocationScore(any(FoundItem.class), any(), any(Integer.class)))
                .thenReturn(List.of(matched));
        when(locationMatchService.calculateTotalLocationMatchScore(any(LostItem.class), any(FoundItem.class)))
                .thenReturn(1.0);

        FoundItemCreateResponse response = foundItemService.create(user.getEmail(), request, image);

        assertThat(response.getFoundItem().getTitle()).isEqualTo("검은 지갑 습득");
        assertThat(response.getFoundItem().getAssociatedBuildingNames()).containsExactly("행정관");
        assertThat(response.getMatchedLostItems())
                .extracting(LostItemMatchResponse::getLocationScore)
                .containsExactly(1.0);
        assertThat(response.getMatchedLostItems())
                .extracting(match -> match.getLostItem().getTitle())
                .containsExactly("검은 지갑 분실");
        verify(campusLocationValidator).validate(any(FoundItemLocationRequest.class));
    }

    @Test
    void getMatches_returnsLocationMatchedLostItems() {
        FoundItem foundItem = foundItem();
        LostItem matched = lostItem("행정관 지갑 분실");
        LostItem ignored = lostItem("멀리 있는 우산 분실");

        when(foundItemRepository.findByIdWithAssociatedBuildings(1L)).thenReturn(Optional.of(foundItem));
        when(lostItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING))
                .thenReturn(List.of(matched, ignored));
        when(locationMatchService.rankLostItemsByLocationScore(foundItem, List.of(matched, ignored), 5))
                .thenReturn(List.of(matched, ignored));
        when(locationMatchService.calculateTotalLocationMatchScore(matched, foundItem)).thenReturn(0.7);
        when(locationMatchService.calculateTotalLocationMatchScore(ignored, foundItem)).thenReturn(0.0);

        List<LostItemMatchResponse> responses = foundItemService.getMatches(1L);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getLocationScore()).isEqualTo(0.7);
        assertThat(responses)
                .extracting(LostItemMatchResponse::getLostItem)
                .extracting(LostItemSummaryResponse::getTitle)
                .containsExactly("행정관 지갑 분실");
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

    private FoundItem foundItem() {
        FoundItem foundItem = FoundItem.builder()
                .user(user())
                .title("검은 지갑 습득")
                .kind("지갑")
                .content("행정관 1층에서 지갑을 주웠습니다.")
                .imageUrl("https://example.com/found.jpg")
                .itemStatus(ItemStatus.SEARCHING)
                .locationType(FoundLocationType.INDOOR)
                .buildingName("행정관")
                .floor(1)
                .build();
        foundItem.addAssociatedBuilding(1, "행정관");
        return foundItem;
    }

    private LostItem lostItem(String title) {
        return LostItem.builder()
                .user(user())
                .title(title)
                .kind("지갑")
                .content("행정관 근처에서 잃어버렸습니다.")
                .imageUrl("https://example.com/lost.jpg")
                .itemStatus(ItemStatus.SEARCHING)
                .build();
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
