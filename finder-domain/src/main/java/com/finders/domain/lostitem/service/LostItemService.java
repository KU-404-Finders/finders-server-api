package com.finders.domain.lostitem.service;

import com.finders.common.dto.lostitem.*;
import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import com.finders.common.enums.ItemStatus;
import com.finders.domain.campus.CampusLocationValidator;
import com.finders.domain.campus.service.CampusLocationMatchService;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.domain.LostItemIndoorSpot;
import com.finders.domain.lostitem.domain.LostItemOutdoorPoint;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.storage.ObjectStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class LostItemService {

    private static final int DEFAULT_MATCH_LIMIT = 5;
    private static final long MAX_IMAGE_SIZE_BYTES = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/png",
            "image/webp"
    );

    private final LostItemRepository lostItemRepository;
    private final FoundItemRepository foundItemRepository;
    private final UserRepository userRepository;
    private final CampusLocationValidator campusLocationValidator;
    private final CampusLocationMatchService locationMatchService;
    private final ObjectStorageService objectStorageService;

    @Transactional(readOnly = true)
    public LostItemResponse getById(Long id) {
        LostItem lostItem = lostItemRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 분실물입니다."));
        return toResponse(lostItem);
    }

    @Transactional
    public LostItemCreateResponse create(String userEmail, LostItemCreateRequest request, MultipartFile image) {
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new IllegalStateException("존재하지 않는 사용자입니다."));

        validateLocations(request);

        String imageUrl = null;
        if (image != null && !image.isEmpty()) {
            validateImage(image);
            imageUrl = objectStorageService.upload(
                    readImageBytes(image),
                    image.getContentType(),
                    "lost-items/" + UUID.randomUUID()
            );
        }

        LostItem lostItem = LostItem.builder()
                .user(user)
                .title(request.getTitle())
                .kind(request.getKind())
                .content(request.getContent())
                .imageUrl(imageUrl)
                .itemStatus(ItemStatus.SEARCHING)
                .build();

        appendIndoorSpots(lostItem, request.getIndoorSpots());
        appendOutdoorPoints(lostItem, request.getOutdoorPoints());

        LostItem saved = lostItemRepository.save(lostItem);
        return LostItemCreateResponse.builder()
                .lostItem(toResponse(saved))
                .matchedFoundItems(findMatchingFoundItems(saved, DEFAULT_MATCH_LIMIT))
                .build();
    }

    @Transactional
    public LostItemResponse completeReturn(String userEmail, Long id) {
        LostItem lostItem = lostItemRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 분실물입니다."));

        if (!lostItem.getUser().getEmail().equals(userEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "작성자만 상태를 변경할 수 있습니다.");
        }

        if (lostItem.getItemStatus() == ItemStatus.RETURNED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 해결 완료된 분실물입니다.");
        }

        lostItem.markReturned();
        return toResponse(lostItem);
    }

    @Transactional(readOnly = true)
    public List<LostItemSummaryResponse> listSearching() {
        return lostItemRepository
                .findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING)
                .stream()
                .map(this::toSummaryResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<FoundItemMatchResponse> getMatches(Long id) {
        LostItem lostItem = lostItemRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 분실물입니다."));
        return findMatchingFoundItems(lostItem, DEFAULT_MATCH_LIMIT);
    }

    private List<FoundItemMatchResponse> findMatchingFoundItems(LostItem lostItem, int limit) {
        List<FoundItem> candidates = foundItemRepository.findByItemStatusOrderByCreatedAtDesc(ItemStatus.SEARCHING);
        return locationMatchService.rankFoundItemsByLocationScore(lostItem, candidates, limit).stream()
                .map(foundItem -> FoundItemMatchResponse.builder()
                        .locationScore(locationMatchService.calculateTotalLocationMatchScore(lostItem, foundItem))
                        .foundItem(toFoundItemSummaryResponse(foundItem))
                        .build())
                .filter(response -> response.getLocationScore() > 0.0)
                .toList();
    }

    private void validateLocations(LostItemCreateRequest request) {
        List<LostItemIndoorRequest> indoor = request.getIndoorSpots() != null ? request.getIndoorSpots() : List.of();
        for (LostItemIndoorRequest spot : indoor) {
            campusLocationValidator.validateIndoorSpot(spot.getBuildingName(), spot.getFloor());
        }

        List<LostItemOutdoorRequest> outdoor = request.getOutdoorPoints() != null ? request.getOutdoorPoints() : List.of();
        for (LostItemOutdoorRequest point : outdoor) {
            campusLocationValidator.validateOutdoorCoordinate(point.getLatitude(), point.getLongitude());
        }
    }

    private void validateImage(MultipartFile image) {
        if (image.getSize() > MAX_IMAGE_SIZE_BYTES) {
            throw new IllegalArgumentException("이미지 크기는 10MB 이하여야 합니다.");
        }
        String contentType = image.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new IllegalArgumentException("이미지는 JPEG, PNG, WEBP 형식만 업로드할 수 있습니다.");
        }
    }

    private byte[] readImageBytes(MultipartFile image) {
        try {
            return image.getBytes();
        } catch (IOException e) {
            throw new IllegalStateException("이미지를 읽는 중 오류가 발생했습니다.", e);
        }
    }

    private void appendIndoorSpots(LostItem lostItem, List<LostItemIndoorRequest> indoorSpots) {
        if (indoorSpots == null || indoorSpots.isEmpty()) {
            return;
        }
        for (int i = 0; i < indoorSpots.size(); i++) {
            LostItemIndoorRequest r = indoorSpots.get(i);
            LostItemIndoorSpot spot = LostItemIndoorSpot.builder()
                    .buildingName(r.getBuildingName())
                    .floor(r.getFloor())
                    .sortOrder(i)
                    .build();
            lostItem.addIndoorSpot(spot);
        }
    }

    private void appendOutdoorPoints(LostItem lostItem, List<LostItemOutdoorRequest> outdoorPoints) {
        if (outdoorPoints == null || outdoorPoints.isEmpty()) {
            return;
        }
        for (int i = 0; i < outdoorPoints.size(); i++) {
            LostItemOutdoorRequest r = outdoorPoints.get(i);
            LostItemOutdoorPoint point = LostItemOutdoorPoint.builder()
                    .latitude(r.getLatitude())
                    .longitude(r.getLongitude())
                    .sortOrder(i)
                    .build();
            lostItem.addOutdoorPoint(point);
        }
    }

    private LostItemResponse toResponse(LostItem lostItem) {
        List<LostItemIndoorResponse> indoor = lostItem.getIndoorSpots().stream()
                .map(s -> LostItemIndoorResponse.builder()
                        .buildingName(s.getBuildingName())
                        .floor(s.getFloor())
                        .sortOrder(s.getSortOrder())
                        .build())
                .toList();

        List<LostItemOutdoorResponse> outdoor = lostItem.getOutdoorPoints().stream()
                .map(p -> LostItemOutdoorResponse.builder()
                        .latitude(p.getLatitude())
                        .longitude(p.getLongitude())
                        .sortOrder(p.getSortOrder())
                        .build())
                .toList();

        return LostItemResponse.builder()
                .id(lostItem.getId())
                .userId(lostItem.getUser().getId())
                .title(lostItem.getTitle())
                .kind(lostItem.getKind())
                .content(lostItem.getContent())
                .imageUrl(lostItem.getImageUrl())
                .itemStatus(lostItem.getItemStatus())
                .indoorSpots(indoor)
                .outdoorPoints(outdoor)
                .createdAt(lostItem.getCreatedAt())
                .updatedAt(lostItem.getUpdatedAt())
                .build();
    }

    private LostItemSummaryResponse toSummaryResponse(LostItem lostItem) {
        return LostItemSummaryResponse.builder()
                .id(lostItem.getId())
                .title(lostItem.getTitle())
                .kind(lostItem.getKind())
                .imageUrl(lostItem.getImageUrl())
                .itemStatus(lostItem.getItemStatus())
                .createdAt(lostItem.getCreatedAt())
                .build();
    }

    private FoundItemSummaryResponse toFoundItemSummaryResponse(FoundItem foundItem) {
        return FoundItemSummaryResponse.builder()
                .id(foundItem.getId())
                .title(foundItem.getTitle())
                .kind(foundItem.getKind())
                .imageUrl(foundItem.getImageUrl())
                .itemStatus(foundItem.getItemStatus())
                .locationType(foundItem.getLocationType())
                .associatedBuildingNames(foundItem.getAssociatedBuildingNames())
                .createdAt(foundItem.getCreatedAt())
                .build();
    }
}
