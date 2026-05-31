package com.finders.domain.campus.service;

import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.ItemStatus;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.domain.LostItemOutdoorPoint;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.domain.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CampusLocationMatchServiceImplTest {

    private CampusLocationMatchService locationMatchService;
    private CampusMapService campusMapService;

    @BeforeEach
    void setUp() {
        campusMapService = new CampusMapServiceImpl(null, null);
        locationMatchService = new CampusLocationMatchServiceImpl(campusMapService);
    }

    @Test
    void rankFoundItemsByLocationScore_matchesOutdoorFoundItemsNearLostPath() {
        List<double[]> pathPoints = List.of(
                new double[]{37.541706, 127.078423},
                new double[]{37.542327, 127.078493},
                new double[]{37.542468, 127.077050},
                new double[]{37.542880, 127.076760},
                new double[]{37.544705, 127.076722}
        );
        LostItem lostItem = lostItemWithOutdoorPath(pathPoints);
        FoundItem millenniumHall = outdoorFoundItem("새천년관 앞", 37.543799, 127.076926);
        FoundItem library = outdoorFoundItem("도서관 앞", 37.542004, 127.074282);
        FoundItem engineering = outdoorFoundItem("신공학관 앞", 37.540945, 127.079646);
        FoundItem studentUnion = outdoorFoundItem("학생회관 앞", 37.542349, 127.078058);
        FoundItem outsideFiftyMeters = outdoorFoundItem("50m 바깥 테스트 포인트", 37.541706, 127.079123);
        List<FoundItem> foundItems = List.of(millenniumHall, library, engineering, studentUnion, outsideFiftyMeters);

        printDistanceAndScore(lostItem, pathPoints, foundItems);

        List<FoundItem> ranked = locationMatchService.rankFoundItemsByLocationScore(
                lostItem,
                foundItems,
                2
        );
        printRankedFoundItems(ranked);

        assertThat(ranked)
                .extracting(FoundItem::getTitle)
                .containsExactly("학생회관 앞", "새천년관 앞");
        assertThat(locationMatchService.calculateOutdoorMatchScore(lostItem, studentUnion)).isGreaterThan(0.95);
        assertThat(locationMatchService.calculateOutdoorMatchScore(lostItem, millenniumHall)).isGreaterThan(0.67);
        assertThat(locationMatchService.calculateOutdoorMatchScore(lostItem, outsideFiftyMeters)).isZero();
        assertThat(locationMatchService.calculateOutdoorMatchScore(lostItem, engineering)).isZero();
        assertThat(locationMatchService.calculateOutdoorMatchScore(lostItem, library)).isZero();
    }

    private void printDistanceAndScore(LostItem lostItem, List<double[]> pathPoints, List<FoundItem> foundItems) {
        System.out.println("분실 경로와 습득 포인트 간 최단거리/매칭 점수");
        for (FoundItem foundItem : foundItems) {
            double distanceMeters = campusMapService.calculateDistancePointToPathMeters(
                    foundItem.getLatitude(),
                    foundItem.getLongitude(),
                    pathPoints
            );
            double score = locationMatchService.calculateOutdoorMatchScore(lostItem, foundItem);
            System.out.printf(
                    "- %s: distance=%.2fm, score=%.4f%n",
                    foundItem.getTitle(),
                    distanceMeters,
                    score
            );
        }
    }

    private void printRankedFoundItems(List<FoundItem> ranked) {
        System.out.println("실제 매칭 게시글 순서");
        for (int i = 0; i < ranked.size(); i++) {
            FoundItem foundItem = ranked.get(i);
            System.out.printf("%d. %s%n", i + 1, foundItem.getTitle());
        }
    }

    private LostItem lostItemWithOutdoorPath(List<double[]> pathPoints) {
        LostItem lostItem = LostItem.builder()
                .user(user())
                .title("경로 기반 분실물")
                .kind("지갑")
                .content("캠퍼스 이동 중 분실했습니다.")
                .itemStatus(ItemStatus.SEARCHING)
                .build();
        for (int i = 0; i < pathPoints.size(); i++) {
            double[] point = pathPoints.get(i);
            lostItem.addOutdoorPoint(LostItemOutdoorPoint.builder()
                    .latitude(point[0])
                    .longitude(point[1])
                    .sortOrder(i)
                    .build());
        }
        return lostItem;
    }

    private FoundItem outdoorFoundItem(String title, double latitude, double longitude) {
        return FoundItem.builder()
                .user(user())
                .title(title)
                .kind("지갑")
                .content(title + "에서 습득했습니다.")
                .imageUrl("https://example.com/found.jpg")
                .itemStatus(ItemStatus.SEARCHING)
                .locationType(FoundLocationType.OUTDOOR)
                .latitude(latitude)
                .longitude(longitude)
                .build();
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
