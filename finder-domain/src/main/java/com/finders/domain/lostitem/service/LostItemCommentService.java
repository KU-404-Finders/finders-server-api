package com.finders.domain.lostitem.service;

import com.finders.common.dto.lostitem.LostItemCommentCreateRequest;
import com.finders.common.dto.lostitem.LostItemCommentResponse;
import com.finders.common.dto.lostitem.LostItemCommentUpdateRequest;
import com.finders.common.enums.PostType;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.domain.LostItemComment;
import com.finders.domain.lostitem.repository.LostItemCommentRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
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
public class LostItemCommentService {

    private static final String COMMENT_NOT_FOUND_MESSAGE = "존재하지 않는 댓글입니다.";
    private static final String COMMENT_FORBIDDEN_MESSAGE = "작성자만 댓글을 수정하거나 삭제할 수 있습니다.";

    private final LostItemCommentRepository lostItemCommentRepository;
    private final LostItemRepository lostItemRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher events;

    @Transactional
    public LostItemCommentResponse create(String userEmail, Long lostItemId, LostItemCommentCreateRequest request) {
        LostItem lostItem = lostItemRepository.findById(lostItemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 분실물입니다."));

        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new IllegalStateException("존재하지 않는 사용자입니다."));

        LostItemComment comment = LostItemComment.builder()
                .lostItem(lostItem)
                .user(user)
                .content(request.getContent())
                .build();

        LostItemComment saved = lostItemCommentRepository.save(comment);

        events.publishEvent(new CommentCreated(
                PostType.LOST,
                lostItem.getId(),
                saved.getId(),
                user.getId(),
                lostItem.getUser().getId(),
                saved.getContent()
        ));

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<LostItemCommentResponse> listByLostItemId(Long lostItemId) {
        if (!lostItemRepository.existsById(lostItemId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 분실물입니다.");
        }

        return lostItemCommentRepository.findByLostItemIdOrderByCreatedAtAsc(lostItemId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public LostItemCommentResponse update(
            String userEmail,
            Long lostItemId,
            Long commentId,
            LostItemCommentUpdateRequest request
    ) {
        LostItemComment comment = getOwnedComment(userEmail, lostItemId, commentId);
        comment.updateContent(request.getContent());
        return toResponse(comment);
    }

    @Transactional
    public void delete(String userEmail, Long lostItemId, Long commentId) {
        LostItemComment comment = getOwnedComment(userEmail, lostItemId, commentId);
        lostItemCommentRepository.delete(comment);
    }

    private LostItemComment getOwnedComment(String userEmail, Long lostItemId, Long commentId) {
        LostItemComment comment = lostItemCommentRepository.findByIdAndLostItemId(commentId, lostItemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, COMMENT_NOT_FOUND_MESSAGE));

        if (!Objects.equals(comment.getUser().getEmail(), userEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, COMMENT_FORBIDDEN_MESSAGE);
        }

        return comment;
    }

    private LostItemCommentResponse toResponse(LostItemComment comment) {
        User author = comment.getUser();
        return LostItemCommentResponse.builder()
                .id(comment.getId())
                .authorUserId(author.getId())
                .authorName(author.getName())
                .content(comment.getContent())
                .createdAt(comment.getCreatedAt())
                .build();
    }
}
