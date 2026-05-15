package com.finders.domain.founditem.service;

import com.finders.common.dto.founditem.FoundItemCreateRequest;
import com.finders.common.dto.founditem.FoundItemLocationRequest;
import com.finders.common.dto.founditem.FoundItemResponse;
import com.finders.common.enums.FoundLocationType;
import com.finders.common.enums.FoundStatus;
import com.finders.domain.campus.CampusLocationValidator;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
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
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FoundItemService {

    private final FoundItemRepository foundItemRepository;
    private final UserRepository userRepository;
    private final CampusLocationValidator campusLocationValidator;
    private final ObjectStorageService objectStorageService;

    private static final long MAX_IMAGE_SIZE_BYTES = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/png",
            "image/webp"
    );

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
        FoundItem foundItem = foundItemRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 습득물입니다."));
        return toResponse(foundItem);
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
        FoundItem saved = foundItemRepository.save(foundItem);
        return toResponse(saved);
    }

    @Transactional
    public FoundItemResponse completeReturn(String userEmail, Long id) {
        FoundItem foundItem = foundItemRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 습득물입니다."));

        if (!foundItem.getUser().getEmail().equals(userEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "작성자만 상태를 변경할 수 있습니다.");
        }

        if (foundItem.getFoundStatus() == FoundStatus.RETURNED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 반환 완료된 습득물입니다.");
        }

        foundItem.markReturned();
        return toResponse(foundItem);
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
                .foundStatus(FoundStatus.SEARCHING)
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
                .foundStatus(foundItem.getFoundStatus())
                .locationType(foundItem.getLocationType())
                .buildingName(foundItem.getBuildingName())
                .floor(foundItem.getFloor())
                .latitude(foundItem.getLatitude())
                .longitude(foundItem.getLongitude())
                .createdAt(foundItem.getCreatedAt())
                .updatedAt(foundItem.getUpdatedAt())
                .build();
    }
}
