package com.finders.domain.founditem.service;

import com.finders.common.dto.founditem.FoundItemCreateRequest;
import com.finders.common.dto.founditem.FoundItemLocationRequest;
import com.finders.common.dto.founditem.FoundItemResponse;
import com.finders.common.dto.founditem.FoundItemSummaryResponse;
import com.finders.common.dto.match.FoundItemMatchesResult;
import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.ItemStatus;
import com.finders.domain.campus.CampusBuilding;
import com.finders.domain.campus.CampusBuildingRegistry;
import com.finders.domain.campus.CampusLocationValidator;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.match.event.FoundItemRegisteredEvent;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FoundItemService {

    private static final long MAX_IMAGE_SIZE_BYTES = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/png",
            "image/webp"
    );

    private final FoundItemRepository foundItemRepository;
    private final UserRepository userRepository;
    private final CampusLocationValidator campusLocationValidator;
    private final CampusBuildingRegistry campusBuildingRegistry;
    private final FoundItemBuildingAssociationResolver buildingAssociationResolver;
    private final ObjectStorageService objectStorageService;
    private final ItemMatchJobService itemMatchJobService;
    private final ApplicationEventPublisher eventPublisher;

    private void validateImage(MultipartFile image) {
        if (image == null || image.isEmpty()) {
            throw new IllegalArgumentException("습득물 사진은 필수입니다.");
        }
        if (image.getSize() > MAX_IMAGE_SIZE_BYTES) {
            throw new IllegalArgumentException("이미지 크기는 10MB 이하여야 합니다.");
        }
        String contentType = image.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new IllegalArgumentException("이미지는 JPEG, PNG, WEBP 형식만 업로드할 수 있습니다.");
        }
    }

    @Transactional(readOnly = true)
    public FoundItemResponse getById(Long id) {
        FoundItem foundItem = foundItemRepository.findByIdWithAssociatedBuildings(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 습득물입니다."));
        return toResponse(foundItem);
    }

    @Transactional(readOnly = true)
    public List<FoundItemSummaryResponse> listByBuilding(String buildingName) {
        if (!campusBuildingRegistry.existsByName(buildingName)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "등록되지 않은 건물명입니다: " + buildingName);
        }

        List<Long> ids = foundItemRepository.findSearchingIdsByAssociatedBuildingName(
                buildingName,
                ItemStatus.SEARCHING
        );
        if (ids.isEmpty()) {
            return List.of();
        }

        Map<Long, FoundItem> foundItemsById = foundItemRepository.findByIdInWithAssociatedBuildings(ids).stream()
                .collect(Collectors.toMap(FoundItem::getId, Function.identity()));

        List<FoundItemSummaryResponse> responses = new ArrayList<>(ids.size());
        for (Long id : ids) {
            FoundItem foundItem = foundItemsById.get(id);
            if (foundItem != null) {
                responses.add(toSummaryResponse(foundItem));
            }
        }
        return responses;
    }

    @Transactional
    public FoundItemResponse create(String userEmail, FoundItemCreateRequest request, MultipartFile image) {
        validateImage(image);

        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new IllegalStateException("존재하지 않는 사용자입니다."));

        FoundItemLocationRequest location = request.getLocation();
        campusLocationValidator.validate(location);

        String imageUrl = objectStorageService.upload(
                readImageBytes(image),
                image.getContentType(),
                "found-items/" + UUID.randomUUID()
        );

        FoundItem foundItem = buildFoundItem(user, request, location, imageUrl);
        appendAssociatedBuildings(foundItem, location);
        FoundItem saved = foundItemRepository.save(foundItem);
        // 매칭 계산은 여기서 하지 않음. 이벤트만 발행 → 커밋 후 리스너가 비동기 스케줄.
        eventPublisher.publishEvent(new FoundItemRegisteredEvent(saved.getId()));
        return toResponse(saved);
    }

    @Transactional
    public FoundItemResponse completeReturn(String userEmail, Long id) {
        FoundItem foundItem = foundItemRepository.findByIdWithAssociatedBuildings(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 습득물입니다."));

        if (!foundItem.getUser().getEmail().equals(userEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "작성자만 상태를 변경할 수 있습니다.");
        }

        if (foundItem.getItemStatus() == ItemStatus.RETURNED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 반환 완료된 습득물입니다.");
        }

        foundItem.markReturned();
        // 더 이상 매칭 조회할 필요 없으므로 Redis 스냅샷 삭제
        itemMatchJobService.deleteFoundItemMatchJob(id);
        return toResponse(foundItem);
    }

    /**
     * GET /found-items/{id}/matches
     * Redis에 저장된 비동기 매칭 결과를 읽음. 계산은 ItemMatchJobRunner가 담당.
     */
    @Transactional(readOnly = true)
    public FoundItemMatchesResult getMatches(Long id) {
        return itemMatchJobService.getFoundItemMatchesResult(id);
    }

    private void appendAssociatedBuildings(FoundItem foundItem, FoundItemLocationRequest location) {
        List<CampusBuilding> buildings = location.getType() == FoundLocationType.INDOOR
                ? buildingAssociationResolver.resolveIndoor(location.getBuildingName())
                : buildingAssociationResolver.resolveOutdoor(location.getLatitude(), location.getLongitude());

        for (CampusBuilding building : buildings) {
            foundItem.addAssociatedBuilding(building.getId(), building.getName());
        }
    }

    private byte[] readImageBytes(MultipartFile image) {
        try {
            return image.getBytes();
        } catch (IOException e) {
            throw new IllegalStateException("이미지를 읽는 중 오류가 발생했습니다.", e);
        }
    }

    private FoundItem buildFoundItem(
            User user,
            FoundItemCreateRequest request,
            FoundItemLocationRequest location,
            String imageUrl
    ) {
        FoundItem.FoundItemBuilder builder = FoundItem.builder()
                .user(user)
                .title(request.getTitle())
                .kind(request.getKind())
                .content(request.getContent())
                .imageUrl(imageUrl)
                .itemStatus(ItemStatus.SEARCHING)
                .locationType(location.getType());
        if (location.getType() == FoundLocationType.INDOOR) {
            builder.buildingName(location.getBuildingName())
                    .floor(location.getFloor());
        } else {
            builder.latitude(location.getLatitude())
                    .longitude(location.getLongitude());
        }
        return builder.build();
    }

    private FoundItemResponse toResponse(FoundItem foundItem) {
        return FoundItemResponse.builder()
                .id(foundItem.getId())
                .userId(foundItem.getUser().getId())
                .title(foundItem.getTitle())
                .kind(foundItem.getKind())
                .content(foundItem.getContent())
                .imageUrl(foundItem.getImageUrl())
                .itemStatus(foundItem.getItemStatus())
                .locationType(foundItem.getLocationType())
                .buildingName(foundItem.getBuildingName())
                .floor(foundItem.getFloor())
                .latitude(foundItem.getLatitude())
                .longitude(foundItem.getLongitude())
                .associatedBuildingNames(foundItem.getAssociatedBuildingNames())
                .createdAt(foundItem.getCreatedAt())
                .updatedAt(foundItem.getUpdatedAt())
                .build();
    }

    private FoundItemSummaryResponse toSummaryResponse(FoundItem foundItem) {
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
