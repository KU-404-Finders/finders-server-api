package com.finders.domain.lostitem.service;

import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import com.finders.common.dto.lostitem.FoundItemMatchResponse;
import com.finders.common.dto.lostitem.LostItemCreateRequest;
import com.finders.common.dto.lostitem.LostItemCreateResponse;
import com.finders.common.dto.lostitem.LostItemIndoorRequest;
import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.ItemStatus;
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
    private FoundItemRepository foundItemRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CampusLocationValidator campusLocationValidator;

    @Mock
    private CampusLocationMatchService locationMatchService;

    @Mock
    private ObjectStorageService objectStorageService;

    @InjectMocks
    private LostItemService lostItemService;

    @Test
    void create_returnsSavedLostItemWithMatchedFoundItems() {
        User user = user();
        LostItemCreateRequest request = lostItemCreateRequest();
        FoundItem matched = foundItem("검은 지갑 습득", FoundLocationType.INDOOR);

        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(lostItemRepository.save(any(LostItem.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(foundItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING))
                .thenReturn(List.of(matched));
        when(locationMatchService.rankFoundItemsByLocationScore(any(LostItem.class), any(), any(Integer.class)))
                .thenReturn(List.of(matched));
        when(locationMatchService.calculateTotalLocationMatchScore(any(LostItem.class), any(FoundItem.class)))
                .thenReturn(0.7);

        LostItemCreateResponse response = lostItemService.create(user.getEmail(), request, null);

        assertThat(response.getLostItem().getTitle()).isEqualTo("검은 지갑 분실");
        assertThat(response.getMatchedFoundItems())
                .extracting(FoundItemMatchResponse::getLocationScore)
                .containsExactly(0.7);
        assertThat(response.getMatchedFoundItems())
                .extracting(match -> match.getFoundItem().getTitle())
                .containsExactly("검은 지갑 습득");
        verify(campusLocationValidator).validateIndoorSpot("행정관", 1);
    }

    @Test
    void getMatches_returnsLocationMatchedFoundItems() {
        LostItem lostItem = lostItem();
        FoundItem matched = foundItem("행정관 지갑 습득", FoundLocationType.INDOOR);
        FoundItem ignored = foundItem("멀리 있는 우산 습득", FoundLocationType.OUTDOOR);

        when(lostItemRepository.findById(1L)).thenReturn(Optional.of(lostItem));
        when(foundItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING))
                .thenReturn(List.of(matched, ignored));
        when(locationMatchService.rankFoundItemsByLocationScore(lostItem, List.of(matched, ignored), 5))
                .thenReturn(List.of(matched, ignored));
        when(locationMatchService.calculateTotalLocationMatchScore(lostItem, matched)).thenReturn(1.0);
        when(locationMatchService.calculateTotalLocationMatchScore(lostItem, ignored)).thenReturn(0.0);

        List<FoundItemMatchResponse> responses = lostItemService.getMatches(1L);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getLocationScore()).isEqualTo(1.0);
        assertThat(responses)
                .extracting(FoundItemMatchResponse::getFoundItem)
                .extracting(FoundItemSummaryResponse::getTitle)
                .containsExactly("행정관 지갑 습득");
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

    private LostItem lostItem() {
        return LostItem.builder()
                .user(user())
                .title("검은 지갑 분실")
                .kind("지갑")
                .content("행정관 근처에서 지갑을 잃어버렸습니다.")
                .itemStatus(ItemStatus.SEARCHING)
                .build();
    }

    private FoundItem foundItem(String title, FoundLocationType locationType) {
        FoundItem.FoundItemBuilder builder = FoundItem.builder()
                .user(user())
                .title(title)
                .kind("지갑")
                .content("습득물입니다.")
                .imageUrl("https://example.com/image.jpg")
                .itemStatus(ItemStatus.SEARCHING)
                .locationType(locationType);

        if (locationType == FoundLocationType.INDOOR) {
            builder.buildingName("행정관").floor(1);
        } else {
            builder.latitude(37.5428785).longitude(127.0752507);
        }

        FoundItem foundItem = builder.build();
        foundItem.addAssociatedBuilding(1, "행정관");
        return foundItem;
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
