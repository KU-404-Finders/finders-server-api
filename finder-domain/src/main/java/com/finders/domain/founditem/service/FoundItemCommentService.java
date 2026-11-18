package com.finders.domain.founditem.service;

import com.finders.common.dto.founditem.FoundItemCommentCreateRequest;
import com.finders.common.dto.founditem.FoundItemCommentResponse;
import com.finders.common.dto.founditem.FoundItemCommentUpdateRequest;
import com.finders.common.enums.PostType;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.domain.FoundItemComment;
import com.finders.domain.founditem.repository.FoundItemCommentRepository;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.notification.CommentCreated;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class FoundItemCommentService {

    private static final String COMMENT_NOT_FOUND_MESSAGE = "존재하지 않는 댓글입니다.";
    private static final String COMMENT_FORBIDDEN_MESSAGE = "작성자만 댓글을 수정하거나 삭제할 수 있습니다.";

    private final FoundItemCommentRepository foundItemCommentRepository;
    private final FoundItemRepository foundItemRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher events;

    @Transactional
    public FoundItemCommentResponse create(String userEmail, Long foundItemId, FoundItemCommentCreateRequest request) {
        FoundItem foundItem = foundItemRepository.findById(foundItemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 습득물입니다."));

        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new IllegalStateException("존재하지 않는 사용자입니다."));

        FoundItemComment comment = FoundItemComment.builder()
                .foundItem(foundItem)
                .user(user)
                .content(request.getContent())
                .build();

        FoundItemComment saved = foundItemCommentRepository.save(comment);

        events.publishEvent(new CommentCreated(
                PostType.FOUND,
                foundItem.getId(),
                saved.getId(),
                user.getId(),
                foundItem.getUser().getId(),
                saved.getContent()
        ));

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<FoundItemCommentResponse> listByFoundItemId(Long foundItemId) {
        if (!foundItemRepository.existsById(foundItemId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 습득물입니다.");
        }

        return foundItemCommentRepository.findByFoundItemIdOrderByCreatedAtAsc(foundItemId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public FoundItemCommentResponse update(
            String userEmail,
            Long foundItemId,
            Long commentId,
            FoundItemCommentUpdateRequest request
    ) {
        FoundItemComment comment = getOwnedComment(userEmail, foundItemId, commentId);
        comment.updateContent(request.getContent());
        return toResponse(comment);
    }

    @Transactional
    public void delete(String userEmail, Long foundItemId, Long commentId) {
        FoundItemComment comment = getOwnedComment(userEmail, foundItemId, commentId);
        foundItemCommentRepository.delete(comment);
    }

    private FoundItemComment getOwnedComment(String userEmail, Long foundItemId, Long commentId) {
        FoundItemComment comment = foundItemCommentRepository.findByIdAndFoundItemId(commentId, foundItemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, COMMENT_NOT_FOUND_MESSAGE));

        if (!Objects.equals(comment.getUser().getEmail(), userEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, COMMENT_FORBIDDEN_MESSAGE);
        }

        return comment;
    }

    private FoundItemCommentResponse toResponse(FoundItemComment comment) {
        User author = comment.getUser();
        return FoundItemCommentResponse.builder()
                .id(comment.getId())
                .authorUserId(author.getId())
                .authorName(author.getName())
                .content(comment.getContent())
                .createdAt(comment.getCreatedAt())
                .build();
    }
}
