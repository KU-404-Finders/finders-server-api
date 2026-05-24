package com.finders.domain.lostitem.service;

import com.finders.common.dto.lostitem.LostItemCommentCreateRequest;
import com.finders.common.dto.lostitem.LostItemCommentResponse;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.domain.LostItemComment;
import com.finders.domain.lostitem.repository.LostItemCommentRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class LostItemCommentService {

    private final LostItemCommentRepository lostItemCommentRepository;
    private final LostItemRepository lostItemRepository;
    private final UserRepository userRepository;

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
    public void delete(String userEmail, Long lostItemId, Long commentId) {
        LostItemComment comment = lostItemCommentRepository.findById(commentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 댓글입니다."));

        if (!Objects.equals(comment.getLostItem().getId(), lostItemId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 댓글입니다.");
        }

        if (!comment.getUser().getEmail().equals(userEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "작성자만 댓글을 삭제할 수 있습니다.");
        }

        lostItemCommentRepository.delete(comment);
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
