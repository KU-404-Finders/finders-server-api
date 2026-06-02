package com.finders.domain.lostitem.service;

import com.finders.common.dto.lostitem.*;
import com.finders.common.dto.match.LostItemMatchesResult;
import com.finders.common.dto.user.MyLostItemsResponse;
import com.finders.common.enums.ItemStatus;
import com.finders.domain.campus.CampusLocationValidator;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.domain.LostItemIndoorSpot;
import com.finders.domain.lostitem.domain.LostItemOutdoorPoint;
import com.finders.domain.lostitem.repository.LostItemCommentRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.match.event.LostItemMatchingInvalidatedEvent;
import com.finders.domain.match.event.LostItemRegisteredEvent;
import com.finders.domain.match.service.ItemMatchJobService;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.storage.ObjectStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class LostItemService {

    private static final long MAX_IMAGE_SIZE_BYTES = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp"
    );

    private static final String NOT_FOUND_MESSAGE = "존재하지 않는 분실물입니다.";
    private static final String FORBIDDEN_MESSAGE = "작성자만 분실물을 수정하거나 삭제할 수 있습니다.";
    private static final String CONFLICT_MESSAGE = "이미 해결 완료된 분실물은 수정·삭제할 수 없습니다.";

    private final LostItemRepository lostItemRepository;
    private final LostItemCommentRepository lostItemCommentRepository;
    private final UserRepository userRepository;
    private final CampusLocationValidator campusLocationValidator;
    private final ObjectStorageService objectStorageService;
    private final ItemMatchJobService itemMatchJobService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public LostItemResponse getById(Long id) {
        LostItem lostItem = lostItemRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND_MESSAGE));
        return toResponse(lostItem);
    }

    @Transactional(readOnly = true)
    public int countByUserId(Long userId) {
        return (int) lostItemRepository.countByUser_Id(userId);
    }

    @Transactional
    public LostItemResponse create(String userEmail, LostItemCreateRequest request, MultipartFile image) {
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
        // 등록 응답은 LostItemResponse만. 매칭은 이벤트 → AFTER_COMMIT → 비동기.
        eventPublisher.publishEvent(new LostItemRegisteredEvent(saved.getId()));
        return toResponse(saved);
    }

    @Transactional
    public LostItemResponse update(String userEmail, Long id, LostItemUpdateRequest request, MultipartFile image) {
        LostItem lostItem = getOwnedSearchingLostItem(userEmail, id);

        validateLocations(request);

        lostItem.updateDetails(request.getTitle(), request.getKind(), request.getContent());

        String previousImageUrl = lostItem.getImageUrl();

        if (image != null && !image.isEmpty()) {
            validateImage(image);
            String imageUrl = objectStorageService.upload(
                    readImageBytes(image),
                    image.getContentType(),
                    "lost-items/" + UUID.randomUUID()
            );
            lostItem.updateImageUrl(imageUrl);
            objectStorageService.deleteIfExists(previousImageUrl);
        }

        lostItem.getIndoorSpots().clear();
        lostItem.getOutdoorPoints().clear();
        appendIndoorSpots(lostItem, request.getIndoorSpots());
        appendOutdoorPoints(lostItem, request.getOutdoorPoints());

        eventPublisher.publishEvent(new LostItemRegisteredEvent(id));
        return toResponse(lostItem);
    }

    @Transactional
    public void delete(String userEmail, Long id) {
        LostItem lostItem = getOwnedSearchingLostItem(userEmail, id);

        objectStorageService.deleteIfExists(lostItem.getImageUrl());

        lostItemCommentRepository.deleteByLostItemId(id);
        itemMatchJobService.deleteLostItemMatchJob(id);
        lostItemRepository.delete(lostItem);
        eventPublisher.publishEvent(new LostItemMatchingInvalidatedEvent(id));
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
        itemMatchJobService.deleteLostItemMatchJob(id);
        eventPublisher.publishEvent(new LostItemMatchingInvalidatedEvent(id));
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
    public MyLostItemsResponse listByUserEmail(String userEmail) {
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new IllegalStateException("존재하지 않는 사용자입니다."));

        List<LostItemSummaryResponse> items = lostItemRepository
                .findByUser_IdOrderByCreatedAtDesc(user.getId())
                .stream()
                .map(this::toSummaryResponse)
                .toList();

        return MyLostItemsResponse.builder()
                .count(items.size())
                .items(items)
                .build();
    }

    /**
     * GET /lost-items/{id}/matches — Redis 스냅샷 조회 (습득물과 동일 패턴)
     */
    @Transactional(readOnly = true)
    public LostItemMatchesResult getMatches(Long id) {
        return itemMatchJobService.getLostItemMatchesResult(id);
    }

    private LostItem getOwnedSearchingLostItem(String userEmail, Long id) {
        LostItem lostItem = lostItemRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND_MESSAGE));

        if (!Objects.equals(lostItem.getUser().getEmail(), userEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, FORBIDDEN_MESSAGE);
        }

        if (lostItem.getItemStatus() != ItemStatus.SEARCHING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, CONFLICT_MESSAGE);
        }

        return lostItem;
    }

    private void validateLocations(LostItemCreateRequest request) {
        validateLocations(request.getIndoorSpots(), request.getOutdoorPoints());
    }

    private void validateLocations(LostItemUpdateRequest request) {
        validateLocations(request.getIndoorSpots(), request.getOutdoorPoints());
    }

    private void validateLocations(
            List<LostItemIndoorRequest> indoorSpots,
            List<LostItemOutdoorRequest> outdoorPoints
    ) {
        List<LostItemIndoorRequest> indoor = indoorSpots != null ? indoorSpots : List.of();
        for (LostItemIndoorRequest spot : indoor) {
            campusLocationValidator.validateIndoorSpot(spot.getBuildingName(), spot.getFloor());
        }

        List<LostItemOutdoorRequest> outdoor = outdoorPoints != null ? outdoorPoints : List.of();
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
                .userName(lostItem.getUser().getName())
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

}
