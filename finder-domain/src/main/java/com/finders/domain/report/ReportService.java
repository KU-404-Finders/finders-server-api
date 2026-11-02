package com.finders.domain.report;

import com.finders.common.dto.report.*;
import com.finders.common.enums.*;
import com.finders.domain.user.repository.UserRepository;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportService {
    private final PostReportRepository reports;
    private final UserRepository users;
    private final FoundItemRepository foundItems;
    private final LostItemRepository lostItems;

    @Transactional
    public ReportResponse create(String email, CreateReportRequest request) {
        if (request == null || request.postType() == null || request.postId() == null || request.postId() < 1
                || request.reason() == null || (request.detail() != null && request.detail().length() > 1000))
            throw new IllegalArgumentException("게시물 종류·ID와 신고 사유를 확인해 주세요.");
        var actor = users.findByEmail(email).orElseThrow(() -> new AccessDeniedException("활성 회원이 아닙니다."));
        users.findByIdForModeration(actor.getId()).orElseThrow(() -> new AccessDeniedException("활성 회원이 아닙니다."));
        // Repeated taps and retries return the original report rather than inflate report counts.
        var existing = reports.findByReporterIdAndPostTypeAndPostId(actor.getId(), request.postType(), request.postId());
        if (existing.isPresent()) return existing.get().response();
        Long ownerId;
        String title;
        if (request.postType() == PostType.FOUND) {
            var post = foundItems.findById(request.postId()).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 습득물입니다."));
            ownerId = post.getUser().getId(); title = post.getTitle();
        } else {
            var post = lostItems.findById(request.postId()).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 분실물입니다."));
            ownerId = post.getUser().getId(); title = post.getTitle();
        }
        if (ownerId.equals(actor.getId())) throw new IllegalArgumentException("본인 게시물은 신고할 수 없습니다.");
        String detail = request.detail() == null ? null : request.detail().strip();
        return reports.save(new PostReport(actor.getId(), ownerId, request.postType(), request.postId(),
                title, request.reason(), detail)).response();
    }

    public List<ReportResponse> mine(String email, int page) {
        if (page < 0) throw new IllegalArgumentException("page는 0 이상이어야 합니다.");
        var user = users.findByEmail(email).orElseThrow(() -> new AccessDeniedException("활성 회원이 아닙니다."));
        return reports.findByReporterIdOrderByIdDesc(user.getId(), PageRequest.of(page, 50))
                .stream().map(PostReport::response).toList();
    }
}
